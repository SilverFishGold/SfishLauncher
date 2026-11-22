package sfish.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import javafx.application.Platform;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

import sfish.auth.Account;
import sfish.auth.MicrosoftAuth;
import sfish.install.Installer;
import sfish.install.LoaderInstaller;
import sfish.install.LoaderType;
import sfish.instance.GameInstance;
import sfish.instance.InstanceStore;
import sfish.instance.ModpackImporter;
import sfish.launch.GameLauncher;
import sfish.launch.JavaManager;
import sfish.net.Downloader;
import sfish.net.Mirror;
import sfish.util.PathUtil;
import sfish.version.VersionJson;
import sfish.version.VersionManifest;

/**
 * 启动器的状态中枢：版本清单、安装、启动、配置与日志。
 * 所有 JavaFX 属性只在 FX 线程修改；网络 / 下载在后台线程执行。
 */
public final class LauncherService {

    public enum State {
        IDLE, LOADING, INSTALLING, STARTING, RUNNING
    }

    private static final String MANIFEST_URL =
            "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final Config config;
    private final Path dataDir;
    private final Mirror mirror;
    private final Downloader downloader;
    private final Installer installer;
    private final JavaManager javaManager;
    private final InstanceStore instanceStore;
    private final ExecutorService worker;
    private final ExecutorService authWorker;
    private final Path configFile;
    private final MicrosoftAuth microsoftAuth = new MicrosoftAuth();
    private final AtomicBoolean msLoginActive = new AtomicBoolean();
    private volatile boolean msLoginCancelled;

    private volatile VersionManifest manifest;
    private final ObjectProperty<VersionManifest> manifestProperty = new SimpleObjectProperty<>();
    private volatile Process gameProcess;
    private long lastBytes;
    private long lastSpeedTime;

    private final ObjectProperty<State> state = new SimpleObjectProperty<>(State.IDLE);
    private final StringProperty status = new SimpleStringProperty("就绪");
    private final DoubleProperty progress = new SimpleDoubleProperty(0);
    private final StringProperty progressDetail = new SimpleStringProperty("");
    private final StringProperty speed = new SimpleStringProperty("");
    private final StringProperty currentFile = new SimpleStringProperty("");
    private final StringProperty installingId = new SimpleStringProperty("");
    private final StringProperty runningId = new SimpleStringProperty("");
    private final StringProperty error = new SimpleStringProperty("");
    private final ObjectProperty<VersionManifest.Entry> selected = new SimpleObjectProperty<>();
    private final ObjectProperty<Account> account = new SimpleObjectProperty<>();
    private final StringProperty microsoftStatus = new SimpleStringProperty("");

    private final ObservableList<VersionManifest.Entry> catalog = FXCollections.observableArrayList();
    private final ObservableList<String> installed = FXCollections.observableArrayList();
    private final ObservableList<String> logs = FXCollections.observableArrayList();
    private final ObservableList<GameInstance> instances = FXCollections.observableArrayList();
    private final ObjectProperty<GameInstance> currentInstance = new SimpleObjectProperty<>();

    public LauncherService() {
        this.dataDir = SfishPaths.dataDir();
        this.configFile = SfishPaths.configFile();
        this.config = Config.load(configFile);
        this.mirror = new Mirror(Mirror.Source.from(config.source));
        this.downloader = new Downloader(msg -> log("[网络] " + msg));
        this.installer = new Installer(dataDir, mirror, downloader);
        this.javaManager = new JavaManager(dataDir, config, downloader);
        this.instanceStore = new InstanceStore(dataDir);
        this.worker = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "sfish-worker");
            t.setDaemon(true);
            return t;
        });
        this.authWorker = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "sfish-auth");
            t.setDaemon(true);
            return t;
        });
        this.account.set(initialAccount());

        try {
            instances.setAll(instanceStore.load(config));
        } catch (Exception e) {
            log("[实例] 读取实例失败：" + e.getMessage());
        }
        GameInstance initial = null;
        for (GameInstance i : instances)
            if (i.id().equals(config.currentInstanceId))
                initial = i;
        if (initial == null && !instances.isEmpty())
            initial = instances.get(0);
        currentInstance.set(initial);
        if (initial != null)
            config.currentInstanceId = initial.id();

        selected.addListener((obs, old, val) -> {
            if (val != null) {
                config.lastVersion = val.id;
                config.save(configFile);
            }
        });

        refreshInstalled();
        loadCache();
        refreshCatalog();
        refreshMicrosoftIfNeeded(false);
    }

    // ---------- 只读属性 ----------

    public Config config() {
        return config;
    }

    public Mirror mirror() {
        return mirror;
    }

    public Installer installer() {
        return installer;
    }

    public JavaManager javaManager() {
        return javaManager;
    }

    public Downloader downloader() {
        return downloader;
    }

    public Path dataDir() {
        return dataDir;
    }

    public Path gameDir() {
        GameInstance i = currentInstance.get();
        return i == null ? dataDir.resolve("game") : i.gameDirPath(dataDir);
    }

    public ObservableList<GameInstance> instances() {
        return instances;
    }

    public ObjectProperty<GameInstance> currentInstanceProperty() {
        return currentInstance;
    }

    public GameInstance currentInstance() {
        return currentInstance.get();
    }

    public void selectInstance(GameInstance instance) {
        if (instance == null)
            return;
        currentInstance.set(instance);
        config.currentInstanceId = instance.id();
        config.save(configFile);
        status.set("实例：" + instance.name());
        if (instance.versionId() == null || instance.versionId().isBlank()) {
            selected.set(null);
            return;
        }
        selectById(instance.versionId());
    }

    public GameInstance createInstance(String name, String versionId, Path customGameDir) throws IOException {
        return createInstance(name, versionId, customGameDir, true);
    }

    public GameInstance createInstance(String name, String versionId, Path customGameDir,
                                       boolean isolated) throws IOException {
        GameInstance i = instanceStore.create(name, versionId, customGameDir,
                InstanceStore.loaderLabel(versionId), isolated);
        instances.add(i);
        selectInstance(i);
        log("[实例] 已创建 " + i.name() + " → " + i.gameDirPath(dataDir)
                + (isolated ? "（版本隔离）" : ""));
        return i;
    }

    public void updateInstance(GameInstance instance, String name, Path gameDir) {
        if (instance == null)
            return;
        instance.setName(name);
        if (gameDir != null)
            instance.setGameDir(gameDir.toAbsolutePath().normalize().toString());
        saveInstance(instance);
        if (instance == currentInstance.get()) {
            currentInstance.set(null);
            currentInstance.set(instance);
        }
    }

    public void saveInstance(GameInstance instance) {
        if (instance == null)
            return;
        try {
            instanceStore.save(instance);
        } catch (IOException e) {
            error.set("保存实例失败：" + e.getMessage());
        }
    }

    public void deleteInstance(GameInstance instance) {
        if (instance == null)
            return;
        boolean wasCurrent = instance == currentInstance.get();
        instanceStore.delete(instance);
        instances.remove(instance);
        if (instances.isEmpty()) {
            try {
                GameInstance def = instanceStore.create("默认实例",
                        selected.get() == null ? "" : selected.get().id, null, null);
                instances.add(def);
                selectInstance(def);
            } catch (IOException e) {
                error.set("重建默认实例失败：" + e.getMessage());
            }
        } else if (wasCurrent) {
            selectInstance(instances.get(0));
        }
        log("[实例] 已删除 " + instance.name());    }

    public void setInstanceVersion(String versionId) {
        GameInstance i = currentInstance.get();
        if (i == null || versionId == null || versionId.isBlank())
            return;
        i.setVersionId(versionId);
        i.setLoader(InstanceStore.loaderLabel(versionId));
        try {
            instanceStore.save(i);
        } catch (IOException e) {
            log("[实例] 保存版本失败：" + e.getMessage());
        }
        if (i == currentInstance.get()) {
            currentInstance.set(null);
            currentInstance.set(i);
        }
        config.lastVersion = versionId;
        config.save(configFile);
        selectById(versionId);
    }

    public void setInstanceGameDir(String dir) {
        GameInstance i = currentInstance.get();
        if (i == null)
            return;
        i.setGameDir(dir == null ? "" : dir);
        try {
            instanceStore.save(i);
        } catch (IOException e) {
            error.set("保存实例目录失败：" + e.getMessage());
        }
    }

    public ObjectProperty<State> stateProperty() {
        return state;
    }

    public State state() {
        return state.get();
    }

    public StringProperty statusProperty() {
        return status;
    }

    public DoubleProperty progressProperty() {
        return progress;
    }

    public StringProperty progressDetailProperty() {
        return progressDetail;
    }

    public StringProperty speedProperty() {
        return speed;
    }

    public StringProperty currentFileProperty() {
        return currentFile;
    }

    public StringProperty installingIdProperty() {
        return installingId;
    }

    public StringProperty runningIdProperty() {
        return runningId;
    }

    public StringProperty errorProperty() {
        return error;
    }

    public ObjectProperty<VersionManifest.Entry> selectedProperty() {
        return selected;
    }

    public ObservableList<VersionManifest.Entry> catalog() {
        return catalog;
    }

    public ObservableList<String> installed() {
        return installed;
    }

    public ObservableList<String> logs() {
        return logs;
    }

    public VersionManifest manifest() {
        return manifest;
    }

    public ObjectProperty<VersionManifest> manifestProperty() {
        return manifestProperty;
    }

    public boolean isInstalled(String id) {
        return id != null && installed.contains(id);
    }

    public boolean isBusy() {
        State s = state.get();
        return s == State.INSTALLING || s == State.STARTING;
    }

    public String javaLabel() {
        return "Java " + Runtime.version().feature() + " · "
                + System.getProperty("java.vendor", "JVM");
    }

    // ---------- 账号 ----------

    public ObjectProperty<Account> accountProperty() {
        return account;
    }

    public Account account() {
        return account.get();
    }

    public StringProperty microsoftStatusProperty() {
        return microsoftStatus;
    }

    public boolean isMicrosoftAccount() {
        Account a = account.get();
        return a != null && a.microsoft();
    }

    public boolean isMicrosoftLoginActive() {
        return msLoginActive.get();
    }

    public void updateOfflineName(String name) {
        if (isMicrosoftAccount())
            return;
        config.username = name;
        config.save(configFile);
        account.set(Account.offline(name));
    }

    /** 在独立认证线程发起设备码登录；回调都在 FX 线程执行。 */
    public void loginMicrosoft(Consumer<MicrosoftAuth.DeviceCode> onCode,
                               Runnable onSuccess, Consumer<String> onError) {
        if (!msLoginActive.compareAndSet(false, true)) {
            onError.accept("已有登录任务正在进行");
            return;
        }
        msLoginCancelled = false;
        microsoftStatus.set("正在获取 Microsoft 登录代码…");
        authWorker.submit(() -> {
            try {
                MicrosoftAuth.DeviceCode code = microsoftAuth.requestDeviceCode();
                fx(() -> onCode.accept(code));
                MicrosoftAuth.Session session = microsoftAuth.awaitLogin(code,
                        () -> msLoginCancelled);
                Account acc = applyMicrosoftSession(session);
                fx(() -> {
                    msLoginActive.set(false);
                    microsoftStatus.set("已登录");
                    onSuccess.run();
                });
            } catch (Exception e) {
                String message = shortMessage(e);
                log("[账号] Microsoft 登录失败：" + message);
                fx(() -> {
                    msLoginActive.set(false);
                    microsoftStatus.set("");
                    if (!msLoginCancelled)
                        onError.accept(message);
                });
            }
        });
    }

    public void cancelMicrosoftLogin() {
        msLoginCancelled = true;
        microsoftStatus.set("");
    }

    public void logoutMicrosoft() {
        config.accountType = "offline";
        config.msAccessToken = "";
        config.msRefreshToken = "";
        config.msName = "";
        config.msUuid = "";
        config.msXuid = "";
        config.msSkin = "";
        config.msExpiresAt = 0;
        config.save(configFile);
        account.set(Account.offline(config.username));
        log("[账号] 已退出 Microsoft 账号");
    }

    private Account initialAccount() {
        if ("microsoft".equals(config.accountType)
                && config.msRefreshToken != null && !config.msRefreshToken.isBlank()
                && config.msName != null && !config.msName.isBlank()) {
            return new Account(config.msName, config.msUuid,
                    config.msAccessToken == null ? "" : config.msAccessToken,
                    "msa", config.msXuid, MicrosoftAuth.CLIENT_ID, "{}", true);
        }
        return Account.offline(config.username);
    }

    private void applyStoredMicrosoftAccount() {
        if (!"microsoft".equals(config.accountType)
                || config.msRefreshToken == null || config.msRefreshToken.isBlank())
            return;
        account.set(new Account(config.msName, config.msUuid,
                config.msAccessToken == null ? "" : config.msAccessToken,
                "msa", config.msXuid, MicrosoftAuth.CLIENT_ID, "{}", true));
    }

    private void refreshMicrosoftIfNeeded(boolean notify) {
        if (msLoginActive.get())
            return;
        if (!"microsoft".equals(config.accountType)
                || config.msRefreshToken == null || config.msRefreshToken.isBlank())
            return;
        if (config.msExpiresAt > System.currentTimeMillis() + 60_000L
                && config.msAccessToken != null && !config.msAccessToken.isBlank()) {
            applyStoredMicrosoftAccount();
            return;
        }
        authWorker.submit(() -> {
            try {
                MicrosoftAuth.Session session = microsoftAuth.refresh(config.msRefreshToken);
                applyMicrosoftSession(session);
            } catch (Exception e) {
                String message = shortMessage(e);
                log("[账号] 正版令牌刷新失败：" + message);
                if (notify)
                    fx(() -> error.set("正版登录已过期，请重新登录：" + message));
            }
        });
    }

    /** 启动前确保正版令牌有效；由工作线程调用。 */
    private Account ensureAccountForLaunch() throws IOException {
        Account acc = account.get();
        if (acc == null)
            acc = initialAccount();
        if (!acc.microsoft())
            return acc;
        if (config.msExpiresAt > System.currentTimeMillis() + 60_000L
                && acc.accessToken() != null && !acc.accessToken().isBlank())
            return acc;
        MicrosoftAuth.Session session = microsoftAuth.refresh(config.msRefreshToken);
        return applyMicrosoftSession(session);
    }

    private Account applyMicrosoftSession(MicrosoftAuth.Session s) {
        Account acc = new Account(s.name(), s.uuid(), s.accessToken(), "msa",
                s.xuid(), MicrosoftAuth.CLIENT_ID, "{}", true);
        config.accountType = "microsoft";
        config.msName = s.name();
        config.msUuid = s.uuid();
        config.msAccessToken = s.accessToken();
        config.msRefreshToken = s.refreshToken();
        config.msXuid = s.xuid();
        config.msSkin = s.skinUrl() == null ? "" : s.skinUrl();
        config.msExpiresAt = s.expiresAt();
        config.save(configFile);
        fx(() -> account.set(acc));
        log("[账号] 已登录 Microsoft 账号：" + s.name());
        return acc;
    }

    // ---------- 初始化 ----------

    private void loadCache() {
        Path cache = SfishPaths.manifestCache();
        if (!Files.isRegularFile(cache))
            return;
        try {
            VersionManifest m = VersionManifest.parse(Files.readString(cache, StandardCharsets.UTF_8));
            if (!m.versions.isEmpty()) {
                manifest = m;
                manifestProperty.set(m);
                applyManifest(m, false);
                status.set("已载入本地版本清单 · 正在同步最新数据");
            }
        } catch (Exception e) {
            log("[清单] 缓存读取失败：" + e.getMessage());
        }
    }

    public void refreshCatalog() {
        if (state.get() != State.IDLE && state.get() != State.LOADING)
            return;
        if (state.get() == State.LOADING)
            return;
        fx(() -> {
            state.set(State.LOADING);
            progress.set(-1);
            status.set(manifest == null ? "正在获取版本清单…" : "正在同步版本清单…");
        });
        worker.submit(() -> {
            try {
                String json = downloader.fetchText(mirror.candidates(MANIFEST_URL));
                VersionManifest m = VersionManifest.parse(json);
                Path cache = SfishPaths.manifestCache();
                Files.createDirectories(cache.getParent());
                Files.writeString(cache, json, StandardCharsets.UTF_8);
                manifest = m;
                manifestProperty.set(m);
                fx(() -> {
                    applyManifest(m, true);
                    state.set(State.IDLE);
                    progress.set(0);
                    progressDetail.set("");
                    status.set("版本清单已更新 · 共 " + m.versions.size() + " 个版本");
                    log("[清单] 已同步 " + m.versions.size() + " 个版本，最新正式版 "
                            + m.latestRelease);
                    resumePendingImport();
                });
            } catch (Exception e) {
                fx(() -> {
                    state.set(State.IDLE);
                    progress.set(-1);
                    if (manifest == null) {
                        status.set("无法获取版本清单，请检查网络");
                        error.set("版本清单获取失败：" + e.getMessage());
                    } else {
                        status.set("网络不可用，正在使用本地缓存清单");
                        resumePendingImport();
                    }
                    log("[清单] 同步失败：" + e.getMessage());
                });
            }
        });
    }

    private void applyManifest(VersionManifest m, boolean keepSelection) {
        GameInstance inst = currentInstance.get();
        String keepId = inst != null && inst.versionId() != null && !inst.versionId().isBlank()
                ? inst.versionId()
                : (keepSelection && selected.get() != null
                        ? selected.get().id : config.lastVersion);
        catalog.setAll(m.sortedNewestFirst());
        syncLocalEntries();
        VersionManifest.Entry next = keepId == null ? null : findCatalog(keepId);
        if (next == null)
            next = m.latestReleaseEntry();
        if (next == null && !catalog.isEmpty())
            next = catalog.get(0);
        selected.set(next);
        if (inst != null && (inst.versionId() == null || inst.versionId().isBlank())
                && next != null) {
            inst.setVersionId(next.id);
            inst.setLoader(InstanceStore.loaderLabel(next.id));
            try {
                instanceStore.save(inst);
            } catch (IOException ignored) {
            }
        }
        refreshInstalled();
    }

    private VersionManifest.Entry findCatalog(String id) {
        if (id == null)
            return null;
        for (VersionManifest.Entry e : catalog)
            if (id.equals(e.id))
                return e;
        return null;
    }

    /** 已安装但不在 Mojang 清单中的版本（加载器版本）以本地条目加入列表。 */
    private void syncLocalEntries() {
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (VersionManifest.Entry e : catalog)
            ids.add(e.id);
        String today = "";
        for (String id : installed) {
            if (id == null || ids.contains(id))
                continue;
            catalog.add(0, new VersionManifest.Entry(id, "", "modded", today, today));
            ids.add(id);
        }
    }

    private void selectById(String id) {
        VersionManifest.Entry e = findCatalog(id);
        if (e == null) {
            e = new VersionManifest.Entry(id, "", "modded", "", "");
            catalog.add(0, e);
        }
        selected.set(e);
    }

    public void select(VersionManifest.Entry entry) {
        if (entry != null)
            selected.set(entry);
    }

    public void refreshInstalled() {
        List<String> ids = installer.installedIds();
        fx(() -> {
            installed.setAll(ids);
            syncLocalEntries();
        });
    }

    // ---------- 整合包 ----------

    /** 导入 Modrinth .mrpack 或 CurseForge 整合包 zip。 */
    public void importModpack(Path archive) {
        importModpack(archive, null);
    }

    private void importModpack(Path archive, GameInstance resumeInstance) {
        if (archive == null || state.get() != State.IDLE)
            return;
        state.set(State.INSTALLING);
        installingId.set("整合包");
        progress.set(0);
        progressDetail.set("准备中");
        speed.set("");
        currentFile.set("");
        status.set("正在读取整合包…");
        log("== 导入整合包 " + archive.getFileName() + " ==");

        worker.submit(() -> {
            Path temp = dataDir.resolve("cache").resolve("import-"
                    + Long.toString(System.currentTimeMillis(), 36));
            try {
                Installer.Listener l = makeListener("整合包");
                ModpackImporter importer = new ModpackImporter(downloader, config.curseForgeKey);
                ModpackImporter.extract(archive, temp);
                ModpackImporter.PackDefinition pack = importer.read(temp);
                if (manifest == null || manifest.find(pack.gameVersion()) == null)
                    throw new IOException("整合包所需版本 " + pack.gameVersion() + " 不在版本清单中");

                GameInstance inst = resumeInstance;
                if (inst == null) {
                    inst = instanceStore.create(pack.name(), pack.gameVersion(), null,
                            pack.loader() == LoaderType.NONE ? "原版" : pack.loader().label, true);
                }
                final GameInstance active = inst;
                Files.createDirectories(dataDir.resolve("downloads"));
                Files.writeString(dataDir.resolve("downloads").resolve("resume-import.txt"),
                        archive.toAbsolutePath() + "\n" + active.id() + "\n",
                        StandardCharsets.UTF_8);
                fx(() -> {
                    if (!instances.contains(active))
                        instances.add(active);
                    selectInstance(active);
                });
                Path game = active.gameDirPath(dataDir);
                Files.createDirectories(game);

                VersionManifest.Entry entry = manifest.find(pack.gameVersion());
                VersionJson vanilla;
                if (!installer.isInstalled(pack.gameVersion())) {
                    String json = downloader.fetchText(mirror.candidates(entry.url));
                    vanilla = VersionJson.parse(json);
                    l.stage("安装原版 " + pack.gameVersion());
                    installer.install(json, vanilla, game, l);
                } else {
                    vanilla = installer.readInstalled(pack.gameVersion());
                }

                String target = pack.gameVersion();
                if (pack.loader() != LoaderType.NONE) {
                    Path installerJava = new GameLauncher(config).javaExecutable();
                    if (pack.loader() == LoaderType.NEOFORGE) {
                        int need = "1.20.1".equals(pack.gameVersion()) ? 17
                                : vanilla.javaMajor > 0 ? vanilla.javaMajor : 21;
                        installerJava = javaManager.ensure(need, msg -> log(msg)).exe();
                    }
                    LoaderInstaller li = new LoaderInstaller(installer, downloader, dataDir,
                            installerJava);
                    LoaderInstaller.Result result = li.install(pack.loader(), pack.gameVersion(),
                            pack.loaderVersion(), vanilla, game, l);
                    target = result.id();
                }

                active.setVersionId(target);
                active.setLoader(InstanceStore.loaderLabel(target));
                instanceStore.save(active);
                game = active.gameDirPath(dataDir);
                Files.createDirectories(game);

                l.stage("下载整合包文件（" + pack.files().size() + " 个）");
                importer.download(pack, game, l);

                String finalTarget = target;
                Files.deleteIfExists(dataDir.resolve("downloads").resolve("resume-import.txt"));
                fx(() -> {
                    if (!installed.contains(finalTarget))
                        installed.add(0, finalTarget);
                    syncLocalEntries();
                    selectInstance(active);
                    selectById(finalTarget);
                    state.set(State.IDLE);
                    installingId.set("");
                    progress.set(1);
                    progressDetail.set("100%");
                    currentFile.set("");
                    speed.set("");
                    status.set("整合包「" + pack.name() + "」导入完成");
                    config.lastVersion = finalTarget;
                    config.save(configFile);
                    log("== 整合包 " + pack.name() + " 导入完成 → " + finalTarget + " ==");
                });
            } catch (Exception e) {
                log("[错误] 导入整合包失败：" + e);
                fx(() -> {
                    state.set(State.IDLE);
                    installingId.set("");
                    progress.set(0);
                    progressDetail.set("");
                    speed.set("");
                    status.set("整合包导入失败：" + shortMessage(e));
                    error.set("整合包导入失败：" + shortMessage(e));
                });
            } finally {
                deleteTree(temp);
            }
        });
    }

    /** 上次关闭时整合包还没下完：重新读取同一个实例，已完成的文件会跳过。 */
    private void resumePendingImport() {
        Path marker = dataDir.resolve("downloads").resolve("resume-import.txt");
        if (!Files.isRegularFile(marker))
            return;
        try {
            List<String> lines = Files.readAllLines(marker, StandardCharsets.UTF_8);
            if (lines.size() < 2)
                return;
            Path archive = Path.of(lines.get(0));
            String instanceId = lines.get(1);
            if (!Files.isRegularFile(archive)) {
                Files.deleteIfExists(marker);
                return;
            }
            GameInstance target = null;
            for (GameInstance i : instances)
                if (i.id().equals(instanceId))
                    target = i;
            if (target == null) {
                Files.deleteIfExists(marker);
                return;
            }
            log("== 继续未完成的整合包下载： " + archive.getFileName() + " ==");
            importModpack(archive, target);
        } catch (Exception e) {
            log("[整合包] 恢复下载失败：" + e.getMessage());
        }
    }

    private static void deleteTree(Path dir) {
        if (dir == null || !Files.exists(dir))
            return;
        try (var walk = Files.walk(dir)) {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignored) {
                }
            });
        } catch (IOException ignored) {
        }
    }

    // ---------- 安装 ----------

    /** 在当前线程（FX）调用；launchAfter 表示安装完成后直接启动。 */
    public void install(VersionManifest.Entry entry, boolean launchAfter) {
        install(entry, LoaderType.NONE, launchAfter);
    }

    /** HMCL 式下载：为这次下载创建一个新实例，名称固定为「版本号 + 加载器类型」。 */
    public void downloadGame(VersionManifest.Entry entry, LoaderType loader) {
        if (entry == null || state.get() != State.IDLE)
            return;
        LoaderType useLoader = loader == null ? LoaderType.NONE : loader;
        String name = entry.id + " " + (useLoader == LoaderType.NONE ? "原版" : useLoader.label);
        try {
            createInstance(name, entry.id, null, true);
        } catch (IOException e) {
            error.set("创建下载实例失败：" + e.getMessage());
            return;
        }
        install(entry, useLoader, false);
    }

    /** 安装原版，并可选继续安装 Fabric / Quilt / Forge。 */
    public void install(VersionManifest.Entry entry, LoaderType loader, boolean launchAfter) {
        if (entry == null || state.get() != State.IDLE)
            return;
        LoaderType useLoader = loader == null ? LoaderType.NONE : loader;
        if (installer.isInstalled(entry.id) && !useLoader.isLoader()) {
            installed.add(entry.id);
            if (launchAfter)
                launch(entry.id);
            return;
        }

        state.set(State.INSTALLING);
        installingId.set(entry.id);
        progress.set(0);
        progressDetail.set("准备中");
        speed.set("");
        currentFile.set("");
        lastSpeedTime = 0;
        lastBytes = 0;
        status.set("正在准备安装 " + entry.id
                + (useLoader.isLoader() ? " · " + useLoader.label : ""));
        log("== 开始安装 " + entry.id
                + (useLoader.isLoader() ? " + " + useLoader.label : "") + " ==");

        worker.submit(() -> {
            String targetId = entry.id;
            try {
                Installer.Listener listener = makeListener(entry.id);
                VersionJson vanilla;
                if (!installer.isInstalled(entry.id)) {
                    String json = downloader.fetchText(mirror.candidates(entry.url));
                    vanilla = VersionJson.parse(json);
                    log("[安装] " + entry.id + " · " + vanilla.typeLabel() + " · Java "
                            + vanilla.javaMajor + "+ · " + vanilla.libraries.size() + " 个依赖");
                    installer.install(json, vanilla, gameDir(), listener);
                } else {
                    vanilla = installer.readInstalled(entry.id);
                    log("[安装] " + entry.id + " 已存在，跳过原版下载");
                }

                if (useLoader.isLoader()) {
                    Path installerJava = new GameLauncher(config).javaExecutable();
                    if (useLoader == LoaderType.NEOFORGE) {
                        int need = "1.20.1".equals(entry.id) ? 17
                                : vanilla.javaMajor > 0 ? vanilla.javaMajor : 21;
                        installerJava = javaManager.ensure(need, msg -> log(msg)).exe();
                    }
                    LoaderInstaller li = new LoaderInstaller(installer, downloader, dataDir,
                            installerJava);
                    LoaderInstaller.Result result = li.install(useLoader, entry.id, vanilla,
                            gameDir(), listener);
                    targetId = result.id();
                    log("[安装] " + useLoader.label + " " + result.loaderVersion()
                            + " 已安装为 " + targetId);
                }

                String finalId = targetId;
                fx(() -> {
                    if (!installed.contains(finalId))
                        installed.add(0, finalId);
                    syncLocalEntries();
                    setInstanceVersion(finalId);
                    selectById(finalId);
                    state.set(State.IDLE);
                    installingId.set("");
                    progress.set(1);
                    progressDetail.set("100%");
                    speed.set("");
                    currentFile.set("");
                    status.set(finalId + " 已安装完成");
                    config.lastVersion = finalId;
                    config.save(configFile);
                    log("== " + finalId + " 安装完成 ==");
                    if (launchAfter)
                        launch(finalId);
                });
            } catch (Exception e) {
                log("[错误] 安装 " + entry.id + " 失败：" + e);
                fx(() -> {
                    state.set(State.IDLE);
                    installingId.set("");
                    progress.set(0);
                    progressDetail.set("");
                    speed.set("");
                    status.set("安装失败：" + shortMessage(e));
                    error.set("安装 " + entry.id + " 失败：" + shortMessage(e));
                });
            }
        });
    }

    private Installer.Listener makeListener(String label) {
        return new Installer.Listener() {
            @Override
            public void stage(String stage) {
                fx(() -> status.set(stage + " · " + label));
            }

            @Override
            public void progress(int done, int total, long doneBytes, long totalBytes,
                                 String current) {
                double pct = totalBytes > 0 ? (double) doneBytes / totalBytes
                        : total > 0 ? (double) done / total : 0;
                updateSpeed(doneBytes);
                String detail = (int) Math.round(pct * 100) + "%";
                if (totalBytes > 0)
                    detail += " · " + PathUtil.humanSize(doneBytes)
                            + " / " + PathUtil.humanSize(totalBytes);
                String finalDetail = detail;
                fx(() -> {
                    progress.set(pct);
                    progressDetail.set(finalDetail);
                    currentFile.set(current == null ? "" : current);
                });
            }

            @Override
            public void log(String line) {
                LauncherService.this.log("  " + line);
            }
        };
    }

    private synchronized void updateSpeed(long bytes) {
        long now = System.currentTimeMillis();
        if (lastSpeedTime == 0) {
            lastSpeedTime = now;
            lastBytes = bytes;
            return;
        }
        long dt = now - lastSpeedTime;
        if (dt < 700)
            return;
        long db = Math.max(0, bytes - lastBytes);
        lastSpeedTime = now;
        lastBytes = bytes;
        double bytesPerSec = db * 1000.0 / dt;
        fx(() -> speed.set(PathUtil.humanSize((long) bytesPerSec) + "/s"));
    }

    // ---------- 启动 ----------

    public void launch(String id) {
        if (id == null || id.isBlank())
            return;
        State s = state.get();
        if (s == State.STARTING || s == State.RUNNING)
            return;
        if (!installer.isInstalled(id)) {
            VersionManifest.Entry e = manifest == null ? null : manifest.find(id);
            if (e != null)
                install(e, true);
            else {
                status.set("版本尚未安装：" + id);
                error.set("版本尚未安装：" + id);
            }
            return;
        }

        state.set(State.STARTING);
        status.set("正在启动 " + id + "…");
        progress.set(-1);
        progressDetail.set("");
        speed.set("");
        currentFile.set("");
        log("== 启动 " + id + " ==");
        setInstanceVersion(id);

        worker.submit(() -> {
            try {
                VersionJson v = installer.readInstalled(id);
                Installer.InstallResult result = installer.resolve(v, gameDir());
                GameLauncher launcher = new GameLauncher(config);
                Account auth = ensureAccountForLaunch();

                fx(() -> status.set("正在检测 Java…"));
                JavaManager.JavaInfo java = javaManager.ensure(v.javaMajor, msg -> {
                    log(msg);
                    fx(() -> status.set(msg.replace("[Java] ", "")));
                });

                log("[启动] 玩家：" + auth.name() + "（" + (auth.microsoft() ? "正版" : "离线")
                        + "） · 内存 " + config.memoryMb + " MB");
                log("[启动] Java：" + java.exe());

                fx(() -> {
                    state.set(State.RUNNING);
                    runningId.set(id);
                    progress.set(-1);
                    status.set("游戏运行中 · " + id);
                });

                Process p = launcher.start(result, auth, this::log, code -> fx(() -> {
                    state.set(State.IDLE);
                    runningId.set("");
                    progress.set(0);
                    progressDetail.set("");
                    speed.set("");
                    status.set("游戏已退出（退出码 " + code + "）");
                    log("== 游戏退出，退出码 " + code + " ==");
                    gameProcess = null;
                }), java.exe());
                gameProcess = p;
            } catch (Exception e) {
                log("[错误] 启动失败：" + e);
                fx(() -> {
                    state.set(State.IDLE);
                    progress.set(0);
                    progressDetail.set("");
                    status.set("启动失败：" + shortMessage(e));
                    error.set("启动 " + id + " 失败：" + shortMessage(e));
                });
            }
        });
    }

    public void stopGame() {
        Process p = gameProcess;
        if (p != null && p.isAlive()) {
            p.destroy();
            status.set("正在结束游戏…");
            log("[启动] 已请求结束游戏进程");
        }
    }

    public void shutdown() {
        worker.shutdownNow();
        authWorker.shutdownNow();
        List<String> copy = List.copyOf(logs);
        try {
            Path logFile = dataDir.resolve("logs").resolve("latest.log");
            Files.createDirectories(logFile.getParent());
            Files.write(logFile, copy, StandardCharsets.UTF_8);
        } catch (IOException ignored) {
        }
    }

    // ---------- 设置 ----------

    public void saveConfig() {
        config.save(configFile);
    }

    public void setDownloadSource(Mirror.Source source) {
        mirror.setSource(source);
        config.source = source.name();
        config.save(configFile);
        log("[设置] 下载源切换为 " + source.label);
    }

    public void setMemory(int mb) {
        config.memoryMb = mb;
        config.save(configFile);
    }

    // ---------- 工具 ----------

    public void log(String line) {
        if (line == null)
            return;
        String stamped = "[" + LocalTime.now().format(TIME) + "] " + line;
        System.out.println(stamped);
        fx(() -> {
            logs.add(stamped);
            if (logs.size() > 1200)
                logs.remove(0, logs.size() - 1000);
        });
    }

    private static String shortMessage(Throwable e) {
        String m = e.getMessage();
        if (m == null || m.isBlank())
            m = e.getClass().getSimpleName();
        return m.length() > 160 ? m.substring(0, 157) + "…" : m;
    }

    private static void fx(Runnable r) {
        if (Platform.isFxApplicationThread())
            r.run();
        else
            Platform.runLater(r);
    }
}
