package sfish.ui.pages;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import javafx.collections.ListChangeListener;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;
import sfish.core.LauncherService;
import sfish.ui.Icons;
import sfish.ui.Theme;
import sfish.ui.Ui;
import sfish.version.VersionManifest;

/** 主页：问候、Hero 启动卡片、概览统计、最近版本。 */
public final class HomePage {

    private final LauncherService service;
    private final Consumer<String> navigate;
    private final ScrollPane view;
    private final VBox content;

    private final Label greeting;
    private final Label heroMeta;
    private final Label heroVersion;
    private final Label heroVersionType;
    private final Button launchBtn;
    private final HBox recentRow;
    private final Label installedValue;
    private final Label latestValue;
    private final Label memoryValue;
    private final Label accountChipLabel;

    public HomePage(LauncherService service, Consumer<String> navigate) {
        this.service = service;
        this.navigate = navigate;

        this.greeting = Ui.label(greetingText() + "，" + accountName(), "page-title");
        Label greetSub = Ui.label("准备好了吗？挑一个版本，向方块世界出发。", "page-subtitle");

        accountChipLabel = Ui.label(accountRole() + " · " + service.javaLabel(), "caption");
        HBox javaChip = new HBox(7, Icons.icon("coffee", 14, Theme.BRAND), accountChipLabel);
        javaChip.getStyleClass().add("soft-chip");
        javaChip.setAlignment(Pos.CENTER_LEFT);

        HBox header = new HBox(12, new VBox(3, greeting, greetSub), Ui.grow(), javaChip);
        header.setAlignment(Pos.CENTER_LEFT);

        // ---------- Hero ----------
        StackPane hero = new StackPane();
        hero.getStyleClass().add("hero");
        hero.setMinHeight(258);
        hero.setPrefHeight(258);

        Pane decor = new Pane();
        decor.setMouseTransparent(true);
        Circle c1 = new Circle(760, 30, 160);
        c1.getStyleClass().add("hero-circle");
        Circle c2 = new Circle(680, 250, 80);
        c2.getStyleClass().add("hero-circle");
        Circle c3 = new Circle(500, 10, 36);
        c3.getStyleClass().add("hero-circle");
        decor.getChildren().addAll(c1, c2, c3);

        StackPane fishWatermark = new StackPane(Icons.fish(190));
        fishWatermark.setOpacity(0.13);
        fishWatermark.setMouseTransparent(true);
        StackPane.setAlignment(fishWatermark, Pos.CENTER_RIGHT);
        fishWatermark.setTranslateX(-22);
        fishWatermark.setTranslateY(6);

        Label eyebrow = Ui.label("MINECRAFT · VANILLA", "hero-eyebrow");
        Label title = Ui.label("向方块世界，出发。", "hero-title");
        Label sub = Ui.label("一键安装并启动原版游戏，离线账号也能直接开玩。", "hero-sub");

        launchBtn = new Button("启动游戏");
        launchBtn.getStyleClass().add("btn-white");
        launchBtn.setGraphic(Icons.filled("play", 16, Theme.BRAND));
        launchBtn.setGraphicTextGap(8);
        launchBtn.setFocusTraversable(false);
        launchBtn.setOnAction(e -> onLaunch());

        Button switchBtn = Ui.button("切换版本", "btn-glass", "layers", javafx.scene.paint.Color.WHITE);
        switchBtn.setOnAction(e -> navigate.accept("instances"));

        HBox actions = new HBox(12, launchBtn, switchBtn);
        actions.setAlignment(Pos.CENTER_LEFT);

        heroMeta = Ui.label("正在载入版本…", "hero-meta");
        HBox metaWrap = new HBox(heroMeta);
        metaWrap.setAlignment(Pos.CENTER_LEFT);

        VBox left = new VBox(7, eyebrow, title, sub, Ui.spacer(10), actions, metaWrap);
        left.setMaxWidth(560);
        HBox.setHgrow(left, Priority.ALWAYS);

        heroVersion = Ui.label("—", "hero-version");
        heroVersionType = Ui.label("CURRENT VERSION", "hero-version-label");
        VBox right = new VBox(0, heroVersion, heroVersionType);
        right.setAlignment(Pos.CENTER_RIGHT);
        right.setMouseTransparent(true);

        HBox heroContent = new HBox(18, left, right);
        heroContent.setPadding(new Insets(26, 32, 24, 32));
        heroContent.setAlignment(Pos.CENTER_LEFT);

        hero.getChildren().addAll(decor, fishWatermark, heroContent);

        // ---------- 统计 ----------
        installedValue = Ui.label("0", "stat-value");
        latestValue = Ui.label("—", "stat-value");
        memoryValue = Ui.label("—", "stat-value");
        HBox stats = new HBox(14,
                statCard("已安装版本", installedValue, "box", "#EAF2FF", Theme.BRAND),
                statCard("最新正式版", latestValue, "sparkles", "#EFF7FF", Theme.BRAND),
                statCard("内存分配", memoryValue, "chip", "#F0F4FF", Theme.BRAND));
        for (Node n : stats.getChildren())
            HBox.setHgrow(n, Priority.ALWAYS);

        // ---------- 最近版本 ----------
        HBox recentHead = new HBox(10, Ui.label("最近版本", "section-title"), Ui.grow());
        Label all = Ui.label("查看全部", "link");
        all.setOnMouseClicked(e -> navigate.accept("download"));
        recentHead.getChildren().add(all);
        recentHead.setAlignment(Pos.CENTER_LEFT);

        recentRow = new HBox(14);

        content = new VBox(18, header, hero, stats, recentHead, recentRow);
        content.setPadding(new Insets(24, 26, 22, 26));

        view = Ui.scroll(content);

        // ---------- 监听 ----------
        service.selectedProperty().addListener((o, a, b) -> updateHero());
        service.accountProperty().addListener((o, a, b) -> {
            greeting.setText(greetingText() + "，" + accountName());
            accountChipLabel.setText(accountRole() + " · " + service.javaLabel());
        });
        service.stateProperty().addListener((o, a, b) -> updateHero());
        service.installingIdProperty().addListener((o, a, b) -> updateHero());
        service.installed().addListener((ListChangeListener<String>) c -> {
            updateStats();
            rebuildRecent();
            updateHero();
        });
        service.catalog().addListener((ListChangeListener<VersionManifest.Entry>) c -> {
            rebuildRecent();
            updateStats();
        });
        service.manifestProperty().addListener((o, a, b) -> updateStats());

        updateStats();
        rebuildRecent();
        updateHero();
    }

    public Node view() {
        return view;
    }

    public void refresh() {
        greeting.setText(greetingText() + "，" + accountName());
        updateStats();
        rebuildRecent();
        updateHero();
        updateMemory();
    }

    private String accountName() {
        return service.account() == null ? service.config().username : service.account().name();
    }

    private String accountRole() {
        return service.account() == null ? "离线账号" : service.account().roleLabel();
    }

    public void refreshName(String name) {
        greeting.setText(greetingText() + "，" + name);
    }

    private Node statCard(String label, Label value, String icon, String bg, javafx.scene.paint.Color fg) {
        HBox box = new HBox(13,
                Ui.iconBubble(icon, fg, bg, 40),
                new VBox(2, value, Ui.label(label, "stat-label")));
        box.getStyleClass().add("stat-card");
        box.setAlignment(Pos.CENTER_LEFT);
        box.setMaxWidth(Double.MAX_VALUE);
        return box;
    }

    // ---------- 状态刷新 ----------

    private void updateStats() {
        installedValue.setText(String.valueOf(service.installed().size()));
        VersionManifest m = service.manifest();
        latestValue.setText(m == null || m.latestRelease == null ? "—" : m.latestRelease);
        updateMemory();
    }

    private void updateMemory() {
        memoryValue.setText(service.config().memoryMb + " MB");
    }

    private void updateHero() {
        VersionManifest.Entry e = service.selectedProperty().get();
        if (e == null) {
            heroVersion.setText("—");
            heroVersionType.setText("CURRENT VERSION");
            heroMeta.setText("正在载入版本…");
            launchBtn.setText("启动游戏");
            launchBtn.setDisable(true);
            return;
        }
        heroVersion.setText(e.id);
        heroVersionType.setText(e.isRelease() ? "RELEASE · CURRENT"
                : e.isSnapshot() ? "SNAPSHOT · CURRENT"
                : "modded".equals(e.type) ? "MODDED · CURRENT" : "LEGACY · CURRENT");
        boolean installed = service.isInstalled(e.id);
        heroMeta.setText((installed ? "已安装 · " : "尚未安装 · ") + e.typeLabel() + " · "
                + e.date());

        LauncherService.State state = service.state();
        boolean busyThis = service.installingIdProperty().get().equals(e.id);
        switch (state) {
            case RUNNING -> {
                launchBtn.setText("结束游戏");
                launchBtn.setGraphic(Icons.filled("stop", 15, Theme.BRAND));
                launchBtn.setDisable(false);
            }
            case INSTALLING, STARTING -> {
                launchBtn.setText(busyThis ? "正在安装…" : "请稍候…");
                launchBtn.setGraphic(Icons.icon("download", 16, Theme.BRAND));
                launchBtn.setDisable(true);
            }
            case LOADING -> {
                launchBtn.setText("正在载入…");
                launchBtn.setDisable(true);
            }
            default -> {
                launchBtn.setText(installed ? "启动游戏" : "下载并启动");
                launchBtn.setGraphic(installed
                        ? Icons.filled("play", 16, Theme.BRAND)
                        : Icons.icon("download", 15, Theme.BRAND));
                launchBtn.setDisable(false);
            }
        }
    }

    private void onLaunch() {
        if (service.state() == LauncherService.State.RUNNING) {
            service.stopGame();
            return;
        }
        VersionManifest.Entry e = service.selectedProperty().get();
        if (e == null)
            return;
        if (service.isInstalled(e.id))
            service.launch(e.id);
        else
            service.install(e, true);
    }

    private void rebuildRecent() {
        recentRow.getChildren().clear();
        List<VersionManifest.Entry> picks = new ArrayList<>();
        Map<String, VersionManifest.Entry> unique = new LinkedHashMap<>();
        VersionManifest m = service.manifest();
        if (m != null) {
            if (m.latestReleaseEntry() != null)
                unique.put(m.latestRelease, m.latestReleaseEntry());
            if (m.latestSnapshotEntry() != null)
                unique.put(m.latestSnapshot, m.latestSnapshotEntry());
        }
        for (String id : service.installed()) {
            VersionManifest.Entry e = findEntry(id);
            if (e != null)
                unique.putIfAbsent(e.id, e);
        }
        for (VersionManifest.Entry e : service.catalog()) {
            if (unique.size() >= 3)
                break;
            unique.putIfAbsent(e.id, e);
        }
        picks.addAll(unique.values());
        if (picks.size() > 3)
            picks = picks.subList(0, 3);

        if (picks.isEmpty()) {
            for (int i = 0; i < 3; i++)
                recentRow.getChildren().add(placeholderCard());
        } else {
            for (VersionManifest.Entry e : picks)
                recentRow.getChildren().add(recentCard(e));
        }
        for (Node n : recentRow.getChildren())
            HBox.setHgrow(n, Priority.ALWAYS);
    }

    private Node recentCard(VersionManifest.Entry e) {
        boolean installed = service.isInstalled(e.id);
        Label id = Ui.label(e.id, "version-id");
        Label badge = Ui.badge(e.typeLabel(), e.isRelease() ? "badge-release"
                : e.isSnapshot() ? "badge-snapshot"
                : "modded".equals(e.type) ? "badge-installed" : "badge-old");
        HBox top = new HBox(8, id, badge, Ui.grow(), Icons.icon("chevron", 14, Theme.MUTED));
        top.setAlignment(Pos.CENTER_LEFT);

        Label meta = Ui.label(e.date() + " · " + (installed ? "已安装" : "未安装"), "version-meta");

        VBox card = new VBox(5, top, meta);
        card.getStyleClass().add("card");
        card.setPadding(new Insets(15, 16, 15, 16));
        card.setCursor(Cursor.HAND);
        card.setMaxWidth(Double.MAX_VALUE);
        card.setOnMouseClicked(ev -> {
            service.select(e);
            navigate.accept("download");
        });
        return card;
    }

    private Node placeholderCard() {
        Label id = Ui.label("载入中", "version-id");
        Label meta = Ui.label("正在获取版本清单", "version-meta");
        VBox card = new VBox(6, id, meta);
        card.getStyleClass().add("card");
        card.setPadding(new Insets(15, 16, 15, 16));
        card.setMaxWidth(Double.MAX_VALUE);
        return card;
    }

    private VersionManifest.Entry findEntry(String id) {
        for (VersionManifest.Entry e : service.catalog())
            if (id.equals(e.id))
                return e;
        VersionManifest m = service.manifest();
        return m == null ? null : m.find(id);
    }

    private static String greetingText() {
        int h = LocalTime.now().getHour();
        if (h < 6)
            return "凌晨好";
        if (h < 9)
            return "早上好";
        if (h < 12)
            return "上午好";
        if (h < 14)
            return "中午好";
        if (h < 18)
            return "下午好";
        return "晚上好";
    }

    /** 占位，保证 Region 导入被使用。 */
    @SuppressWarnings("unused")
    private static Region spacerRegion() {
        return new Region();
    }
}
