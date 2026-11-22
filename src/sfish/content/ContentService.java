package sfish.content;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import javafx.application.Platform;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;

import sfish.core.LauncherService;
import sfish.net.Downloader;
import sfish.util.PathUtil;

/** 资源中心的搜索、版本加载与下载。 */
public final class ContentService {

    private final LauncherService launcher;
    private final Downloader downloader;
    private final ExecutorService worker;
    private final Queue<DownloadJob> downloadQueue = new ConcurrentLinkedQueue<>();

    private final ObservableList<Project> results = FXCollections.observableArrayList();
    private final ObservableList<ProjectVersion> versions = FXCollections.observableArrayList();
    private final ObjectProperty<Project> selected = new SimpleObjectProperty<>();
    private final ObjectProperty<ProjectVersion> selectedVersion = new SimpleObjectProperty<>();
    private final BooleanProperty loading = new SimpleBooleanProperty(false);
    private final BooleanProperty downloading = new SimpleBooleanProperty(false);
    private final StringProperty status = new SimpleStringProperty("");
    private final DoubleProperty progress = new SimpleDoubleProperty(0);
    private final StringProperty progressText = new SimpleStringProperty("");

    private ContentSource source = ContentSource.MODRINTH;

    public ContentService(LauncherService launcher, Downloader downloader) {
        this.launcher = launcher;
        this.downloader = downloader;
        this.worker = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "sfish-content");
            t.setDaemon(true);
            return t;
        });
    }

    public ObservableList<Project> results() {
        return results;
    }

    public ObservableList<ProjectVersion> versions() {
        return versions;
    }

    public ObjectProperty<Project> selectedProperty() {
        return selected;
    }

    public ObjectProperty<ProjectVersion> selectedVersionProperty() {
        return selectedVersion;
    }

    public BooleanProperty loadingProperty() {
        return loading;
    }

    public BooleanProperty downloadingProperty() {
        return downloading;
    }

    public StringProperty statusProperty() {
        return status;
    }

    public DoubleProperty progressProperty() {
        return progress;
    }

    public StringProperty progressTextProperty() {
        return progressText;
    }

    public ContentSource source() {
        return source;
    }

    public void setSource(ContentSource source) {
        this.source = source;
    }

    public String gameVersion() {
        if (launcher.selectedProperty().get() == null)
            return "";
        String id = launcher.selectedProperty().get().id;
        try {
            var raw = launcher.installer().readRaw(id);
            String parent = sfish.version.VersionJson.parse(raw).inheritsFrom;
            if (parent != null && !parent.isBlank())
                return parent;
        } catch (Exception ignored) {
        }
        String low = id.toLowerCase();
        if (low.startsWith("fabric-loader-") || low.startsWith("quilt-loader-")) {
            int dash = id.lastIndexOf('-');
            return dash > 0 ? id.substring(dash + 1) : id;
        }
        if (low.contains("-forge-"))
            return id.substring(0, low.indexOf("-forge-"));
        if (low.startsWith("neoforge-"))
            return id.substring(id.lastIndexOf('-') + 1);
        return id;
    }

    public void search(ContentType type, String query, String loader) {
        search(type, query, loader, 0, 20);
    }

    public void search(ContentType type, String query, String loader, int offset, int limit) {
        if (loading.get())
            return;
        loading.set(true);
        status.set("正在搜索 " + type.label + "…");
        results.clear();
        versions.clear();
        selected.set(null);
        selectedVersion.set(null);
        String gv = gameVersion();
        ContentSource src = source;
        worker.submit(() -> {
            try {
                ContentClient client = client(src);
                List<Project> list = client.search(type, query, gv, loader, offset, limit);
                Platform.runLater(() -> {
                    results.setAll(list);
                    loading.set(false);
                    status.set("找到 " + list.size() + " 个结果 · " + src.label
                            + (gv.isBlank() ? "" : " · " + gv));
                    if (!list.isEmpty())
                        select(list.get(0), loader);
                });
            } catch (Exception e) {
                Platform.runLater(() -> {
                    loading.set(false);
                    status.set(e.getMessage());
                });
            }
        });
    }

    public void select(Project project, String loader) {
        selected.set(project);
        versions.clear();
        selectedVersion.set(null);
        if (project == null)
            return;
        loading.set(true);
        status.set("正在读取 " + project.title() + " 的版本…");
        String gv = gameVersion();
        worker.submit(() -> {
            try {
                List<ProjectVersion> list = client(project.source())
                        .versions(project, gv, loader);
                Platform.runLater(() -> {
                    list.sort(java.util.Comparator.comparing(v -> !v.isRelease()));
                    versions.setAll(list);
                    if (!list.isEmpty())
                        selectedVersion.set(list.get(0));
                    loading.set(false);
                    status.set(list.isEmpty()
                            ? "没有适配 " + (gv.isBlank() ? "当前版本" : gv) + " 的文件"
                            : "共 " + list.size() + " 个可用文件");
                });
            } catch (Exception e) {
                Platform.runLater(() -> {
                    loading.set(false);
                    status.set(e.getMessage());
                });
            }
        });
    }

    private record DownloadJob(Project project, ProjectVersion version, Consumer<String> toast) {
    }

    /** 加入下载队列；同一时间只下载一个文件，其余排队，不阻塞其他模组的下载按钮。 */
    public void download(Project project, ProjectVersion version, Consumer<String> toast) {
        if (project == null || version == null || version.url() == null)
            return;
        downloadQueue.add(new DownloadJob(project, version, toast));
        downloading.set(true);
        progressText.set("排队中…");
        worker.submit(this::drainDownloads);
    }

    public record ResolvedDependency(Project project, ProjectVersion version) {
    }

    /**
     * 递归解析 required 前置模组，自动选当前游戏版本/加载器可用文件。
     * 回调在 JavaFX 线程；失败时只报告错误，不阻塞主模组加入待下载。
     */
    public void resolveDependencies(Project root, ProjectVersion rootVersion, String loader,
                                    Consumer<List<ResolvedDependency>> done,
                                    Consumer<String> failed) {
        if (root == null || rootVersion == null)
            return;
        String gv = gameVersion();
        worker.submit(() -> {
            try {
                ContentClient client = client(root.source());
                List<ResolvedDependency> out = new ArrayList<>();
                Set<String> seen = new HashSet<>();
                seen.add(root.id() + ":" + rootVersion.id());
                Deque<ProjectVersion> queue = new ArrayDeque<>();
                queue.add(rootVersion);
                while (!queue.isEmpty() && out.size() < 40) {
                    ProjectVersion current = queue.poll();
                    List<ProjectVersion.Dependency> deps = current.dependencies();
                    if (deps == null)
                        continue;
                    for (ProjectVersion.Dependency dep : deps) {
                        if (dep == null || !dep.required() || dep.projectId() == null
                                || dep.projectId().isBlank())
                            continue;
                        Project project = client.project(dep.projectId(), root.type());
                        if (project == null)
                            continue;
                        ProjectVersion version = dep.versionId() == null ? null
                                : client.version(dep.versionId());
                        if (version == null) {
                            List<ProjectVersion> list = client.versions(project, gv, loader);
                            // NeoForge 1.20.1 生态里很多前置仍只标 Forge，退回 forge 再找。
                            if (list.isEmpty() && "neoforge".equalsIgnoreCase(loader)
                                    && gv != null && gv.startsWith("1.20"))
                                list = client.versions(project, gv, "forge");
                            if (list.isEmpty())
                                list = client.versions(project, gv, "");
                            if (dep.versionId() != null) {
                                for (ProjectVersion v : list)
                                    if (dep.versionId().equals(v.id())) {
                                        version = v;
                                        break;
                                    }
                            }
                            if (version == null) {
                                list.sort(java.util.Comparator.comparing(v -> !v.isRelease()));
                                if (!list.isEmpty())
                                    version = list.get(0);
                            }
                        }
                        if (version == null || version.url() == null)
                            continue;
                        Path installed = launcher.gameDir()
                                .resolve(project.type().folder)
                                .resolve(version.fileName());
                        if (Files.isRegularFile(installed))
                            continue;
                        String key = project.id() + ":" + version.id();
                        if (!seen.add(key))
                            continue;
                        out.add(new ResolvedDependency(project, version));
                        queue.add(version);
                    }
                }
                List<ResolvedDependency> result = List.copyOf(out);
                Platform.runLater(() -> done.accept(result));
            } catch (Exception e) {
                Platform.runLater(() -> failed.accept(e.getMessage() == null
                        ? e.getClass().getSimpleName() : e.getMessage()));
            }
        });
    }

    private void drainDownloads() {
        DownloadJob job;
        while ((job = downloadQueue.poll()) != null) {
            downloadOne(job);
        }
        Platform.runLater(() -> {
            downloading.set(false);
            progress.set(1);
            progressText.set("队列已完成");
        });
    }

    private void downloadOne(DownloadJob job) {
        try {
            Project project = job.project();
            ProjectVersion version = job.version();
            Path base = launcher.gameDir().resolve(project.type().folder);
            if (project.type() == ContentType.MODPACK)
                base = base.resolve(safe(project.slug() == null ? project.id() : project.slug()));
            Files.createDirectories(base);
            Path target = base.resolve(version.fileName());
            Platform.runLater(() -> {
                progress.set(0);
                progressText.set("准备下载 " + version.fileName());
            });
            downloader.download(List.of(version.url()), target, version.sha1(),
                    version.fileName(), (done, total) -> {
                        double pct = total > 0 ? (double) done / total : -1;
                        Platform.runLater(() -> {
                            progress.set(pct);
                            progressText.set(total > 0
                                    ? (int) Math.round(pct * 100) + "% · "
                                            + PathUtil.humanSize(done) + " / "
                                            + PathUtil.humanSize(total)
                                    : PathUtil.humanSize(done));
                        });
                    });
            Platform.runLater(() -> {
                progress.set(1);
                progressText.set("已保存 " + version.fileName());
                job.toast().accept("已下载：" + target);
            });
        } catch (Exception e) {
            Platform.runLater(() -> {
                progressText.set("下载失败");
                job.toast().accept("下载失败：" + e.getMessage());
            });
        }
    }

    private ContentClient client(ContentSource src) throws IOException {
        if (src == ContentSource.CURSEFORGE) {
            if (launcher.config().curseForgeKey == null
                    || launcher.config().curseForgeKey.isBlank())
                throw new IOException("请先在设置中填写 CurseForge API Key");
            return new CurseForgeClient(launcher.config().curseForgeKey);
        }
        return new ModrinthClient();
    }

    private static String safe(String s) {
        return s.replaceAll("[\\\\/:*?\"<>|]", "_");
    }

    public void shutdown() {
        worker.shutdownNow();
    }
}
