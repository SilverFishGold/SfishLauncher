package sfish.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import javafx.animation.FadeTransition;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.BooleanBinding;
import javafx.collections.ListChangeListener;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.effect.DropShadow;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.TransferMode;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Rectangle;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.util.Duration;
import sfish.core.Config;
import sfish.core.LauncherService;
import sfish.content.ContentService;
import sfish.ui.pages.ContentPage;
import sfish.ui.pages.DownloadPage;
import sfish.ui.pages.HomePage;
import sfish.ui.pages.InstancesPage;
import sfish.ui.pages.ModsPage;
import sfish.ui.pages.TerracottaPage;
import sfish.ui.pages.SettingsPage;

/** 主窗口：无边框圆角窗体 + 侧栏导航 + 页面容器 + 状态栏。 */
public final class MainWindow {

    private static final double WIDTH = 1140;
    private static final double HEIGHT = 720;
    private static final double SHADOW = 16;

    private final Stage stage;
    private final LauncherService service;
    private final StackPane root = new StackPane();
    private final StackPane window = new StackPane();
    private final ImageView backgroundView = new ImageView();
    private final Region backdrop = new Region();
    private final StackPane pageHost = new StackPane();
    private final Label crumb = Ui.label("主页", "window-title");
    private final Label sourceLabel = Ui.label("自动选择", "caption");
    private final Label accountName = new Label();
    private final Label accountRole = new Label();
    private final StackPane avatarBox = new StackPane();
    private final Circle statusDot = new Circle(4);
    private final Label statusText = new Label();
    private final Label statusMeta = new Label();
    private final ProgressBar statusProgress = new ProgressBar();
    private final HBox progressBox = new HBox(8);
    private final Toast toast;
    private final LogOverlay logOverlay;
    private final DownloadManagerOverlay downloadManager;
    private final MicrosoftLoginDialog loginDialog;

    private final HomePage homePage;
    private final InstancesPage instancesPage;
    private final DownloadPage downloadPage;
    private final ContentPage contentPage;
    private final ModsPage modsPage;
    private final TerracottaPage terracottaPage;
    private final SettingsPage settingsPage;
    private final ContentService contentService;

    private final List<NavItem> navItems = new ArrayList<>();
    private String currentPage = "home";
    private double dragX;
    private double dragY;

    public MainWindow(Stage stage, LauncherService service) {
        this.stage = stage;
        this.service = service;

        StackPane toastLayer = new StackPane();
        toast = new Toast(toastLayer);
        logOverlay = new LogOverlay(service, toast);

        homePage = new HomePage(service, this::showPage);
        instancesPage = new InstancesPage(service, toast::show, this::showPage, stage);
        downloadPage = new DownloadPage(service, toast::show, this::showPage);
        contentService = new ContentService(service, service.downloader());
        downloadManager = new DownloadManagerOverlay(service, contentService);
        contentPage = new ContentPage(service, contentService, toast::show, this::showPage);
        modsPage = new ModsPage(service, contentService, toast::show);
        terracottaPage = new TerracottaPage(service, toast::show);
        settingsPage = new SettingsPage(service, () -> stage, toast::show,
                this::onSettingsChanged, this::onNameChanged, this::openMicrosoftLogin);
        loginDialog = new MicrosoftLoginDialog(service, toast::show);

        root.setPadding(new Insets(SHADOW));
        root.setStyle("-fx-background-color: transparent;");

        StackPane shadowWrap = new StackPane(window);
        shadowWrap.setEffect(new DropShadow(34, 0, 12, Color.rgb(18, 45, 100, 0.22)));
        shadowWrap.setMaxSize(WIDTH, HEIGHT);

        window.getStyleClass().add("window");
        window.setMinSize(WIDTH, HEIGHT);
        window.setPrefSize(WIDTH, HEIGHT);
        window.setMaxSize(WIDTH, HEIGHT);
        Rectangle clip = new Rectangle(WIDTH, HEIGHT);
        clip.setArcWidth(44);
        clip.setArcHeight(44);
        window.setClip(clip);

        VBox sidebar = buildSidebar();
        VBox main = new VBox();
        main.getChildren().addAll(buildTitleBar(), pageHost, buildStatusBar());
        VBox.setVgrow(pageHost, Priority.ALWAYS);
        pageHost.getStyleClass().add("page-host");
        HBox frame = new HBox(sidebar, main);
        HBox.setHgrow(main, Priority.ALWAYS);
        backgroundView.setManaged(false);
        backgroundView.setMouseTransparent(true);
        backgroundView.setFitWidth(WIDTH);
        backgroundView.setFitHeight(HEIGHT);
        backgroundView.setPreserveRatio(false);
        backgroundView.setVisible(false);
        backdrop.setMouseTransparent(true);
        window.getChildren().addAll(backgroundView, backdrop, frame);

        root.getChildren().addAll(shadowWrap, toastLayer, logOverlay.node(),
                downloadManager.node(), loginDialog.node());
        applyAppearance();

        window.setOnDragOver(e -> {
            if (e.getDragboard().hasFiles() && hasModpackFile(e.getDragboard()))
                e.acceptTransferModes(TransferMode.COPY);
            e.consume();
        });
        window.setOnDragDropped(e -> {
            boolean ok = false;
            if (e.getDragboard().hasFiles()) {
                for (java.io.File f : e.getDragboard().getFiles()) {
                    String n = f.getName().toLowerCase();
                    if (n.endsWith(".mrpack") || n.endsWith(".zip")) {
                        service.importModpack(f.toPath());
                        showPage("instances");
                        toast.show("已开始导入整合包：" + f.getName());
                        ok = true;
                        break;
                    }
                }
            }
            e.setDropCompleted(ok);
            e.consume();
        });

        pageHost.getChildren().add(homePage.view());
        updateAccount(service.account());
        updateNav("home");
        updateSource();
        updateStatusDot();

        service.installed().addListener((ListChangeListener<String>) c -> updateInstalledBadge());
        service.stateProperty().addListener((o, a, b) -> updateStatusDot());
        service.accountProperty().addListener((o, a, b) -> {
            updateAccount(b);
            homePage.refresh();
        });
        service.errorProperty().addListener((o, a, b) -> {
            if (b != null && !b.isBlank()) {
                toast.show(b, true);
                service.errorProperty().set("");
            }
        });
        updateInstalledBadge();
    }

    public StackPane root() {
        return root;
    }

    /** 启动动画：海面鱼跃后展开为启动器。 */
    public void playIntro() {
        LaunchIntro intro = new LaunchIntro();
        root.getChildren().add(intro.node());
        intro.play(() -> root.getChildren().remove(intro.node()));
    }

    public void openPage(String key) {
        showPage(key);
    }

    public void openMicrosoftLoginDialog() {
        loginDialog.show();
    }

    public void installScene() {
        stage.initStyle(StageStyle.TRANSPARENT);
        Scene scene = new Scene(root, WIDTH + SHADOW * 2, HEIGHT + SHADOW * 2, Color.TRANSPARENT);
        scene.getStylesheets().add(Objects.requireNonNull(
                getClass().getResource("/sfish.css")).toExternalForm());
        scene.addEventFilter(KeyEvent.KEY_PRESSED, e -> {
            if (e.getCode() == KeyCode.ESCAPE && logOverlay.isShowing())
                logOverlay.hide();
            if (e.getCode() == KeyCode.ESCAPE)
                downloadManager.hide();
        });
        stage.setTitle("SFish");
        stage.getIcons().add(Theme.appIcon());
        stage.setResizable(false);
        stage.setScene(scene);
        applyAppearance();
        stage.setOnCloseRequest(e -> {
            service.log("[启动器] 正在退出");
            contentService.shutdown();
            service.shutdown();
        });
    }

    // ---------- 侧栏 ----------

    private VBox buildSidebar() {
        VBox sidebar = new VBox(0);
        sidebar.getStyleClass().add("sidebar");
        sidebar.setPrefWidth(208);
        sidebar.setMinWidth(208);
        sidebar.setMaxWidth(208);
        sidebar.setPadding(new Insets(22, 16, 18, 16));

        StackPane logoMark = new StackPane(Icons.fish(21));
        logoMark.getStyleClass().add("logo-mark");
        logoMark.setMinSize(40, 40);
        logoMark.setPrefSize(40, 40);
        logoMark.setMaxSize(40, 40);

        Label logoTitle = Ui.label("SFish", "logo-title");
        Label logoSub = Ui.label("MINECRAFT LAUNCHER", "logo-sub");
        HBox logo = new HBox(11, logoMark, new VBox(-2, logoTitle, logoSub));
        logo.setAlignment(Pos.CENTER_LEFT);
        logo.setPadding(new Insets(0, 0, 0, 4));

        VBox nav = new VBox(4);
        NavItem home = new NavItem("home", "home", "主页");
        NavItem instances = new NavItem("instances", "box", "实例");
        NavItem download = new NavItem("download", "download", "下载游戏");
        NavItem mods = new NavItem("mods", "sparkles", "模组");
        NavItem multiplayer = new NavItem("multiplayer", "globe", "联机");
        NavItem settings = new NavItem("settings", "sliders", "设置");
        navItems.add(home);
        navItems.add(instances);
        navItems.add(download);
        navItems.add(mods);
        navItems.add(multiplayer);
        navItems.add(settings);
        nav.getChildren().addAll(home, instances, download, mods, multiplayer, settings);
        VBox.setMargin(nav, new Insets(30, 0, 0, 0));

        Region grow = Ui.grow();

        avatarBox.getChildren().add(Icons.avatar(service.config().username, 34));
        accountName.setText(service.config().username);
        accountName.getStyleClass().add("account-name");
        accountRole.setText("离线账号");
        accountRole.getStyleClass().add("account-role");
        VBox accountText = new VBox(1, accountName, accountRole);
        HBox account = new HBox(10, avatarBox, accountText, Ui.grow(),
                Icons.icon("sliders", 14, Theme.MUTED));
        account.getStyleClass().add("account-card");
        account.setAlignment(Pos.CENTER_LEFT);
        account.setOnMouseClicked(e -> showPage("settings"));
        account.setCursor(javafx.scene.Cursor.HAND);

        Label foot = Ui.label("v0.1.0 · JavaFX", "sidebar-foot");
        foot.setPadding(new Insets(8, 0, 0, 4));

        sidebar.getChildren().addAll(logo, nav, grow, account, foot);
        return sidebar;
    }

    private final class NavItem extends HBox {
        private final String key;
        private final String iconName;
        private final StackPane iconBox = new StackPane();
        private final Label text;

        NavItem(String key, String iconName, String label) {
            super(11);
            this.key = key;
            this.iconName = iconName;
            this.text = new Label(label);

            iconBox.setMinSize(18, 18);
            iconBox.setPrefSize(18, 18);
            iconBox.setMaxSize(18, 18);
            iconBox.getChildren().add(Icons.icon(iconName, 18, Theme.INK_2));

            getStyleClass().add("nav-item");
            setAlignment(Pos.CENTER_LEFT);
            getChildren().addAll(iconBox, text);
            setOnMouseClicked(e -> showPage(key));
        }

        void addBadge(Label badge) {
            getChildren().addAll(Ui.grow(), badge);
        }

        void setActive(boolean active) {
            getStyleClass().remove("active");
            if (active)
                getStyleClass().add("active");
            iconBox.getChildren().setAll(Icons.icon(iconName, 18,
                    active ? Theme.BRAND : Theme.INK_2));
        }
    }

    // ---------- 顶栏 ----------

    private HBox buildTitleBar() {
        HBox bar = new HBox(10);
        bar.getStyleClass().add("titlebar");
        bar.setMinHeight(64);
        bar.setPrefHeight(64);
        bar.setAlignment(Pos.CENTER_LEFT);

        Label brand = Ui.label("SFish", "crumb");
        Label slash = Ui.label("/", "crumb");
        HBox crumbs = new HBox(7, brand, slash, crumb);
        crumbs.setAlignment(Pos.CENTER_LEFT);

        Circle dot = new Circle(3.5, Color.web("#35B37E"));
        HBox sourceChip = new HBox(6, dot, sourceLabel);
        sourceChip.getStyleClass().add("source-chip");
        sourceChip.setAlignment(Pos.CENTER_LEFT);
        sourceChip.setOnMouseClicked(e -> showPage("settings"));

        Button logBtn = Ui.iconButton("file", "运行日志", Theme.INK_2, "");
        logBtn.setOnAction(e -> logOverlay.toggle());

        Button minBtn = new Button();
        minBtn.setGraphic(Icons.icon("minus", 16, Theme.INK_2));
        minBtn.getStyleClass().addAll("window-btn");
        minBtn.setOnAction(e -> stage.setIconified(true));

        Button closeBtn = new Button();
        closeBtn.setGraphic(Icons.icon("x", 16, Theme.INK_2));
        closeBtn.getStyleClass().addAll("window-btn", "close-btn");
        closeBtn.setOnAction(e -> {
            service.log("[启动器] 正在退出");
            contentService.shutdown();
            service.shutdown();
            stage.close();
            javafx.application.Platform.exit();
        });

        Region separator = new Region();
        separator.setMinSize(1, 18);
        separator.setPrefSize(1, 18);
        separator.setMaxSize(1, 18);
        separator.setStyle("-fx-background-color: #E8EFFA;");

        bar.getChildren().addAll(crumbs, Ui.grow(), sourceChip, logBtn, separator, minBtn, closeBtn);

        bar.setOnMousePressed(e -> {
            dragX = e.getScreenX() - stage.getX();
            dragY = e.getScreenY() - stage.getY();
        });
        bar.setOnMouseDragged(e -> {
            stage.setX(e.getScreenX() - dragX);
            stage.setY(e.getScreenY() - dragY);
        });
        return bar;
    }

    // ---------- 状态栏 ----------

    private HBox buildStatusBar() {
        HBox bar = new HBox(9);
        bar.getStyleClass().add("statusbar");
        bar.setMinHeight(42);
        bar.setPrefHeight(42);
        bar.setAlignment(Pos.CENTER_LEFT);

        statusDot.getStyleClass().add("status-dot");
        statusText.getStyleClass().add("status-text");
        statusText.textProperty().bind(Bindings.createStringBinding(() -> {
            if (service.state() != LauncherService.State.IDLE)
                return service.statusProperty().get();
            if (contentService.downloadingProperty().get())
                return "正在下载模组…";
            return service.statusProperty().get();
        }, service.stateProperty(), service.statusProperty(),
                contentService.downloadingProperty()));
        statusText.setMaxWidth(420);

        statusProgress.setPrefWidth(150);
        statusProgress.setMinWidth(110);
        statusProgress.setPrefHeight(6);
        statusProgress.progressProperty().bind(Bindings.createDoubleBinding(() -> {
            if (service.state() != LauncherService.State.IDLE)
                return service.progressProperty().get();
            if (contentService.downloadingProperty().get())
                return contentService.progressProperty().get();
            return 0.0;
        }, service.stateProperty(), service.progressProperty(),
                contentService.downloadingProperty(), contentService.progressProperty()));

        statusMeta.getStyleClass().add("status-meta");
        statusMeta.textProperty().bind(Bindings.createStringBinding(() -> {
            if (service.state() == LauncherService.State.IDLE
                    && contentService.downloadingProperty().get()) {
                String d = contentService.progressTextProperty().get();
                return d == null ? "" : d;
            }
            String d = service.progressDetailProperty().get();
            String s = service.speedProperty().get();
            String base = d == null ? "" : d;
            if (s != null && !s.isBlank())
                base = base.isBlank() ? s : base + " · " + s;
            return base;
        }, service.stateProperty(), service.progressDetailProperty(), service.speedProperty(),
                contentService.downloadingProperty(), contentService.progressTextProperty()));

        progressBox.getChildren().addAll(statusProgress, statusMeta);
        progressBox.setAlignment(Pos.CENTER_LEFT);
        progressBox.setCursor(javafx.scene.Cursor.HAND);
        progressBox.setOnMouseClicked(e -> downloadManager.show());
        javafx.scene.control.Tooltip.install(progressBox,
                new javafx.scene.control.Tooltip("打开下载管理"));
        BooleanBinding busy = Bindings.createBooleanBinding(() -> {
            LauncherService.State s = service.state();
            return s == LauncherService.State.LOADING || s == LauncherService.State.INSTALLING
                    || s == LauncherService.State.STARTING
                    || contentService.downloadingProperty().get();
        }, service.stateProperty(), contentService.downloadingProperty());
        Ui.bindVisible(progressBox, busy);

        Button logLink = Ui.button("运行日志", "btn-text", "file", Theme.BRAND);
        logLink.setOnAction(e -> logOverlay.toggle());

        bar.getChildren().addAll(statusDot, statusText, progressBox, Ui.grow(), logLink,
                Ui.label("SFish 0.1.0", "status-meta"));
        return bar;
    }

    // ---------- 页面 ----------

    private static boolean hasModpackFile(javafx.scene.input.Dragboard db) {
        for (java.io.File f : db.getFiles()) {
            String n = f.getName().toLowerCase();
            if (n.endsWith(".mrpack") || n.endsWith(".zip"))
                return true;
        }
        return false;
    }

    private void showPage(String key) {
        if (key == null)
            return;
        if (key.equals(currentPage)) {
            if ("download".equals(key))
                downloadPage.onShow();
            if ("mods".equals(key))
                modsPage.onShow();
            return;
        }
        Node page = switch (key) {
            case "instances" -> instancesPage.view();
            case "download" -> downloadPage.view();
            case "mods" -> modsPage.view();
            case "multiplayer" -> terracottaPage.view();
            case "settings" -> settingsPage.view();
            default -> homePage.view();
        };
        pageHost.getChildren().setAll(page);
        currentPage = key;
        crumb.setText(switch (key) {
            case "instances" -> "实例库";
            case "download" -> "下载游戏";
            case "mods" -> "模组";
            case "multiplayer" -> "联机";
            case "settings" -> "设置";
            default -> "主页";
        });
        updateNav(key);
        if ("instances".equals(key))
            instancesPage.onShow();
        if ("download".equals(key))
            downloadPage.onShow();
        if ("mods".equals(key))
            modsPage.onShow();
        if ("multiplayer".equals(key))
            terracottaPage.onShow();
        if ("home".equals(key))
            homePage.refresh();

        FadeTransition fade = new FadeTransition(Duration.millis(140), page);
        fade.setFromValue(0.35);
        fade.setToValue(1);
        fade.play();
    }

    private void updateNav(String key) {
        for (NavItem item : navItems)
            item.setActive(item.key.equals(key));
    }

    private void updateSource() {
        sourceLabel.setText(service.mirror().source().label);
    }

    private void updateInstalledBadge() {
        // 版本库入口已合并到下载游戏页，不再显示侧栏计数。
    }

    private void updateAccount(sfish.auth.Account account) {
        if (account == null)
            account = sfish.auth.Account.offline(service.config().username);
        accountName.setText(account.name());
        accountRole.setText(account.roleLabel());
        avatarBox.getChildren().setAll(Icons.avatar(account.name(), 34));
    }

    private void openMicrosoftLogin() {
        loginDialog.show();
    }

    private void updateStatusDot() {
        LauncherService.State s = service.state();
        statusDot.setFill(switch (s) {
            case INSTALLING, STARTING, LOADING -> Theme.BRAND;
            case RUNNING -> Color.web("#35B37E");
            default -> Color.web("#9FB0C6");
        });
    }

    private void onSettingsChanged() {
        applyAppearance();
        updateSource();
        homePage.refresh();
    }

    private void applyAppearance() {
        Config cfg = service.config();
        boolean dark = "dark".equalsIgnoreCase(cfg.themeMode)
                || ("auto".equalsIgnoreCase(cfg.themeMode) && systemDark());
        String accent = cfg.accentColor == null || cfg.accentColor.isBlank()
                ? "#2F6BFF" : cfg.accentColor;
        Color a;
        try {
            a = Color.web(accent);
        } catch (Exception e) {
            a = Color.web("#2F6BFF");
        }
        String bg = dark ? "#0F172A"
                : (cfg.backgroundColor == null || cfg.backgroundColor.isBlank()
                        ? "#F5F8FF" : cfg.backgroundColor);
        String ink = dark ? "#E8EEF9" : "#16233B";
        String ink2 = dark ? "#AAB8CC" : "#5B6B85";
        String muted = dark ? "#8090A8" : "#8B9AB0";
        String soft = toHex(a.interpolate(dark ? Color.BLACK : Color.WHITE,
                dark ? 0.70 : 0.88));
        String soft2 = toHex(a.interpolate(dark ? Color.BLACK : Color.WHITE,
                dark ? 0.82 : 0.95));
        String darkBrand = dark ? toHex(a.interpolate(Color.WHITE, 0.18))
                : toHex(a.deriveColor(0, 1, 0.82, 1));
        String image = cfg.backgroundImage == null ? "" : cfg.backgroundImage.trim();
        boolean hasImage = !image.isBlank()
                && java.nio.file.Files.isRegularFile(java.nio.file.Path.of(image));
        String panel;
        String panelSoft;
        String panelHover;
        String line;
        if (hasImage) {
            panel = dark ? "rgba(15,23,42,0.88)" : "rgba(255,255,255,0.88)";
            panelSoft = dark ? "rgba(15,23,42,0.76)" : "rgba(255,255,255,0.74)";
            panelHover = dark ? "rgba(30,44,68,0.88)" : "rgba(240,246,255,0.88)";
            line = dark ? "rgba(120,145,180,0.35)" : "rgba(120,150,200,0.30)";
        } else if (dark) {
            panel = "#182236";
            panelSoft = "#1B2740";
            panelHover = "#243554";
            line = "#2A3852";
        } else {
            panel = toHex(a.interpolate(Color.WHITE, 0.96));
            panelSoft = toHex(a.interpolate(Color.WHITE, 0.92));
            panelHover = toHex(a.interpolate(Color.WHITE, 0.89));
            line = toHex(a.interpolate(Color.WHITE, 0.78));
        }
        root.getStyleClass().remove("dark");
        if (dark)
            root.getStyleClass().add("dark");
        root.setStyle("-fx-background-color: transparent;"
                + "-brand: " + toHex(a) + ";"
                + "-brand-dark: " + darkBrand + ";"
                + "-brand-soft: " + soft + ";"
                + "-brand-soft-2: " + soft2 + ";"
                + "-bg: " + bg + ";"
                + "-ink: " + ink + ";"
                + "-ink-2: " + ink2 + ";"
                + "-muted: " + muted + ";"
                + "-panel: " + panel + ";"
                + "-panel-soft: " + panelSoft + ";"
                + "-panel-hover: " + panelHover + ";"
                + "-line: " + line + ";");
        window.setStyle("-fx-background-color: " + bg + "; -fx-background-radius: 22;"
                + "-ink: " + ink + "; -ink-2: " + ink2 + "; -muted: " + muted + ";"
                + "-panel: " + panel + "; -panel-soft: " + panelSoft + ";"
                + "-panel-hover: " + panelHover + "; -line: " + line + ";");
        if (hasImage) {
            try {
                Image img = new Image(java.nio.file.Path.of(image).toUri().toString(), true);
                backgroundView.setImage(img);
                backgroundView.setOpacity(Math.max(0.2,
                        Math.min(1.0, cfg.backgroundOpacity)));
                backgroundView.setVisible(true);
            } catch (Exception e) {
                backgroundView.setVisible(false);
            }
        } else {
            backgroundView.setImage(null);
            backgroundView.setVisible(false);
        }
        String veil = hasImage
                ? (dark ? "rgba(0,0,0,0.20)" : "rgba(255,255,255,0.12)")
                : "rgba(0,0,0,0)";
        backdrop.setStyle("-fx-background-color: " + veil + ";");
        Theme.setBrand(a);
        updateNav(currentPage);
    }

    private static String toHex(Color c) {
        return String.format("#%02X%02X%02X",
                (int) Math.round(c.getRed() * 255),
                (int) Math.round(c.getGreen() * 255),
                (int) Math.round(c.getBlue() * 255));
    }

    private static Boolean systemDarkCache;

    private static boolean systemDark() {
        if (systemDarkCache != null)
            return systemDarkCache;
        try {
            Process p = new ProcessBuilder("reg", "query",
                    "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize",
                    "/v", "AppsUseLightTheme")
                    .redirectErrorStream(true).start();
            String out = new String(p.getInputStream().readAllBytes(),
                    java.nio.charset.StandardCharsets.UTF_8);
            systemDarkCache = out.contains("0x0");
        } catch (Exception e) {
            systemDarkCache = false;
        }
        return systemDarkCache;
    }

    private void onNameChanged(String name) {
        if (service.isMicrosoftAccount())
            return;
        homePage.refreshName(name);
    }
}
