package sfish.ui.pages;

import java.awt.Desktop;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;
import java.util.function.Supplier;

import javafx.animation.PauseTransition;
import javafx.geometry.HPos;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Slider;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.scene.control.Toggle;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Window;
import javafx.util.Duration;
import sfish.auth.Account;
import sfish.auth.OfflineAuth;
import sfish.core.LauncherService;
import sfish.net.Mirror;
import sfish.ui.Icons;
import sfish.ui.Theme;
import sfish.ui.Ui;

/** 设置：账号、性能、下载、Java、目录与关于。全部自动保存。 */
public final class SettingsPage {

    private final LauncherService service;
    private final Supplier<Window> owner;
    private final Consumer<String> toast;
    private final Runnable onChanged;
    private final Consumer<String> onNameChanged;

    private final ScrollPane view;
    private final TextField nameField;
    private final StackPane accountAvatar;
    private final Label uuidLabel;
    private final Label accountTitle;
    private final Label accountSubtitle;
    private final Label accountBadge;
    private final VBox offlineBox;
    private final Button msLoginBtn;
    private final Button msLogoutBtn;
    private final Slider memorySlider;
    private final Label memoryValue;
    private final TextField widthField;
    private final TextField heightField;
    private final CheckBox fullscreen;
    private final Label sourceHint;
    private final TextField javaField;
    private final TextField jvmField;
    private final TextField gameDirField;
    private final TextField cfKeyField;
    private final ColorPicker accentPicker;
    private final ColorPicker bgPicker;
    private final TextField bgImageField;
    private final ToggleGroup modeGroup = new ToggleGroup();
    private final Slider bgOpacitySlider;
    private final Label bgOpacityValue;
    private final Runnable onMicrosoftLogin;

    private final PauseTransition saveTimer = new PauseTransition(Duration.millis(500));
    private boolean loading = true;

    public SettingsPage(LauncherService service, Supplier<Window> owner, Consumer<String> toast,
                        Runnable onChanged, Consumer<String> onNameChanged,
                        Runnable onMicrosoftLogin) {
        this.service = service;
        this.owner = owner;
        this.toast = toast;
        this.onChanged = onChanged;
        this.onNameChanged = onNameChanged;
        this.onMicrosoftLogin = onMicrosoftLogin;

        VBox content = new VBox(16);
        content.setPadding(new Insets(24, 26, 24, 26));

        Label title = Ui.title("设置");
        Label sub = Ui.subtitle("所有更改都会自动保存到 data/sfish.properties");
        HBox saveChip = new HBox(7, Icons.icon("check", 14, Theme.SUCCESS),
                Ui.label("自动保存", "caption"));
        saveChip.getStyleClass().add("soft-chip");
        saveChip.setAlignment(Pos.CENTER_LEFT);

        HBox header = new HBox(12, new VBox(3, title, sub), Ui.grow(), saveChip);
        header.setAlignment(Pos.CENTER_LEFT);

        // 账号
        accountAvatar = Icons.avatar(service.config().username, 44);
        accountTitle = Ui.label("本地离线档案", "card-title");
        accountSubtitle = Ui.label("存档与局域网联机时显示此名称", "hint");
        accountBadge = Ui.badge("离线模式", "badge-installed");
        HBox profile = new HBox(12, accountAvatar,
                new VBox(2, accountTitle, accountSubtitle),
                Ui.grow(), accountBadge);
        profile.setAlignment(Pos.CENTER_LEFT);

        nameField = new TextField(service.config().username);
        nameField.getStyleClass().add("field");
        nameField.setPromptText("玩家名，最多 16 个字符");
        nameField.setTextFormatter(new TextFormatter<String>(change ->
                change.getControlNewText().length() <= 16 ? change : null));
        uuidLabel = Ui.label("离线 UUID · " + OfflineAuth.offlineUuid(service.config().username), "hint");
        nameField.textProperty().addListener((o, a, b) -> {
            uuidLabel.setText("离线 UUID · " + OfflineAuth.offlineUuid(b));
            accountAvatar.getChildren().setAll(Icons.avatar(b, 44));
            scheduleSave();
        });
        offlineBox = new VBox(9, nameField, uuidLabel);

        msLoginBtn = Ui.button("使用 Microsoft 登录", "btn-primary", "user",
                javafx.scene.paint.Color.WHITE);
        msLoginBtn.setOnAction(e -> onMicrosoftLogin.run());
        msLogoutBtn = Ui.button("退出登录", "btn-ghost", "x", Theme.INK_2);
        msLogoutBtn.setOnAction(e -> {
            service.logoutMicrosoft();
            toast.accept("已退出 Microsoft 账号");
            updateAccountUi();
        });
        HBox accountActions = new HBox(10, msLoginBtn, msLogoutBtn);
        accountActions.setAlignment(Pos.CENTER_LEFT);

        VBox accountCard = card("玩家账号", "user",
                profile,
                offlineBox,
                accountActions,
                Ui.label("正版登录后可进入 online-mode 服务器；只保存刷新令牌，不保存密码。", "hint"));

        // 性能
        memoryValue = Ui.label(service.config().memoryMb + " MB", "link");
        memoryValue.setStyle("-fx-font-size: 16px; -fx-font-weight: bold;");
        HBox memoryHead = new HBox(8, Ui.label("内存分配", "card-title"), Ui.grow(), memoryValue);
        memoryHead.setAlignment(Pos.CENTER_LEFT);

        memorySlider = new Slider(1024, 8192, clampMemory(service.config().memoryMb));
        memorySlider.setBlockIncrement(256);
        memorySlider.setMajorTickUnit(1024);
        memorySlider.setMinorTickCount(3);
        memorySlider.setShowTickMarks(false);
        memorySlider.setShowTickLabels(false);
        memorySlider.valueProperty().addListener((o, a, b) -> {
            int mb = (int) (Math.round(b.doubleValue() / 256.0) * 256);
            memoryValue.setText(mb + " MB");
            scheduleSave();
        });

        widthField = digitField(service.config().width > 0 ? String.valueOf(service.config().width) : "");
        heightField = digitField(service.config().height > 0 ? String.valueOf(service.config().height) : "");
        HBox resRow = new HBox(8, widthField, Ui.label("×", "caption"), heightField,
                Ui.label("留空使用游戏默认分辨率", "hint"));
        resRow.setAlignment(Pos.CENTER_LEFT);
        widthField.setPrefWidth(78);
        heightField.setPrefWidth(78);
        widthField.textProperty().addListener((o, a, b) -> scheduleSave());
        heightField.textProperty().addListener((o, a, b) -> scheduleSave());

        fullscreen = new CheckBox("全屏启动");
        fullscreen.setSelected(service.config().fullscreen);
        fullscreen.selectedProperty().addListener((o, a, b) -> scheduleSave());

        VBox perfCard = card("启动性能", "chip",
                memoryHead, memorySlider,
                Ui.label("建议 2048–4096 MB；分配过大可能影响系统流畅度。", "hint"),
                divider(),
                Ui.label("窗口尺寸", "card-title"),
                resRow,
                fullscreen);

        // 外观
        accentPicker = new ColorPicker(color(service.config().accentColor, "#2F6BFF"));
        accentPicker.setPrefWidth(150);
        bgPicker = new ColorPicker(color(service.config().backgroundColor, "#F5F8FF"));
        bgPicker.setPrefWidth(150);
        accentPicker.valueProperty().addListener((o, a, b) -> {
            if (loading)
                return;
            service.config().accentColor = hex(b);
            scheduleSave();
            if (onChanged != null)
                onChanged.run();
        });
        bgPicker.valueProperty().addListener((o, a, b) -> {
            if (loading)
                return;
            service.config().backgroundColor = hex(b);
            scheduleSave();
            if (onChanged != null)
                onChanged.run();
        });

        bgImageField = new TextField(service.config().backgroundImage);
        bgImageField.getStyleClass().add("field");
        bgImageField.setEditable(false);
        bgImageField.setPromptText("未选择背景图片");
        Button chooseBg = new Button("选择图片");
        chooseBg.getStyleClass().add("btn-ghost");
        chooseBg.setOnAction(e -> {
            FileChooser fc = new FileChooser();
            fc.setTitle("选择启动器背景图片");
            fc.getExtensionFilters().add(new FileChooser.ExtensionFilter(
                    "图片", "*.png", "*.jpg", "*.jpeg", "*.gif", "*.bmp"));
            File f = fc.showOpenDialog(owner.get());
            if (f == null)
                return;
            service.config().backgroundImage = f.getAbsolutePath();
            bgImageField.setText(f.getAbsolutePath());
            scheduleSave();
            if (onChanged != null)
                onChanged.run();
        });
        Button clearBg = new Button("清除");
        clearBg.getStyleClass().add("btn-ghost");
        clearBg.setOnAction(e -> {
            service.config().backgroundImage = "";
            bgImageField.clear();
            scheduleSave();
            if (onChanged != null)
                onChanged.run();
        });
        HBox bgRow = new HBox(8, bgImageField, chooseBg, clearBg);
        HBox.setHgrow(bgImageField, Priority.ALWAYS);

        HBox presets = new HBox(8);
        String[][] themes = {
                {"蓝", "#2F6BFF"}, {"青", "#0EA5A4"}, {"绿", "#22A06B"},
                {"紫", "#7C5CFC"}, {"橙", "#F97316"}, {"粉", "#E5487A"}
        };
        var presetBase = new java.util.HashMap<Button, String>();
        for (String[] theme : themes) {
            Button b = new Button();
            b.setPrefSize(30, 30);
            b.setMinSize(30, 30);
            b.setMaxSize(30, 30);
            String base = "-fx-background-color: " + theme[1]
                    + "; -fx-background-radius: 15; -fx-cursor: hand;"
                    + "-fx-border-radius: 15; -fx-border-width: 3;";
            presetBase.put(b, base);
            boolean active = hex(accentPicker.getValue()).equalsIgnoreCase(theme[1]);
            b.setStyle(base + (active
                    ? "-fx-border-color: white; -fx-effect: dropshadow(gaussian, rgba(30,70,150,.35), 8, .2, 0, 2);"
                    : "-fx-border-color: transparent;"));
            b.setTooltip(new javafx.scene.control.Tooltip(theme[0]));
            b.setOnAction(e -> {
                for (Node n : presets.getChildren()) {
                    if (n instanceof Button other && presetBase.containsKey(other))
                        other.setStyle(presetBase.get(other) + "-fx-border-color: transparent;");
                }
                b.setStyle(base
                        + "-fx-border-color: white; -fx-effect: dropshadow(gaussian, rgba(30,70,150,.35), 8, .2, 0, 2);");
                javafx.scene.paint.Color c = javafx.scene.paint.Color.web(theme[1]);
                accentPicker.setValue(c);
                bgPicker.setValue(c.interpolate(javafx.scene.paint.Color.WHITE, 0.94));
            });
            presets.getChildren().add(b);
        }

        HBox modeSeg = new HBox(2);
        modeSeg.getStyleClass().add("seg-group");
        for (String[] mode : new String[][]{{"浅色", "light"}, {"深色", "dark"},
                {"跟随系统", "auto"}}) {
            ToggleButton b = new ToggleButton(mode[0]);
            b.getStyleClass().add("seg");
            b.setUserData(mode[1]);
            b.setToggleGroup(modeGroup);
            b.setSelected(mode[1].equalsIgnoreCase(service.config().themeMode)
                    || ("auto".equals(mode[1]) && (service.config().themeMode == null
                            || service.config().themeMode.isBlank())));
            b.setFocusTraversable(false);
            b.setOnAction(e -> {
                if (!b.isSelected())
                    b.setSelected(true);
                service.config().themeMode = mode[1];
                scheduleSave();
                if (onChanged != null)
                    onChanged.run();
            });
            modeSeg.getChildren().add(b);
        }
        bgOpacityValue = Ui.label(String.format("%.0f%%",
                service.config().backgroundOpacity * 100), "link");
        bgOpacitySlider = new Slider(0.2, 1.0, service.config().backgroundOpacity);
        bgOpacitySlider.setBlockIncrement(0.1);
        bgOpacitySlider.setMaxWidth(Double.MAX_VALUE);
        bgOpacitySlider.valueProperty().addListener((o, a, b) -> {
            bgOpacityValue.setText(String.format("%.0f%%", b.doubleValue() * 100));
            if (loading)
                return;
            service.config().backgroundOpacity = b.doubleValue();
            scheduleSave();
            if (onChanged != null)
                onChanged.run();
        });
        HBox opacityHead = new HBox(8, Ui.label("背景不透明度", "card-title"),
                Ui.grow(), bgOpacityValue);
        opacityHead.setAlignment(Pos.CENTER_LEFT);

        VBox appearanceCard = card("外观", "sparkles",
                Ui.label("主题模式", "card-title"),
                modeSeg,
                Ui.label("主题预设", "card-title"),
                presets,
                Ui.label("主题色", "card-title"),
                accentPicker,
                Ui.label("背景颜色", "card-title"),
                bgPicker,
                divider(),
                opacityHead,
                bgOpacitySlider,
                Ui.label("背景图片", "card-title"),
                bgRow,
                Ui.label("图片会铺满启动器背景，建议使用 16:9 PNG/JPG。", "hint"));

        // 下载
        sourceHint = Ui.label("", "hint");
        sourceHint.setWrapText(true);
        HBox sourceSeg = new HBox(2);
        sourceSeg.getStyleClass().add("seg-group");
        ToggleGroup sourceGroup = new ToggleGroup();
        for (Mirror.Source s : Mirror.Source.values()) {
            ToggleButton b = new ToggleButton(s.label);
            b.getStyleClass().add("seg");
            b.setUserData(s);
            b.setToggleGroup(sourceGroup);
            b.setSelected(service.mirror().source() == s);
            b.setFocusTraversable(false);
            b.setOnAction(e -> {
                if (!b.isSelected())
                    b.setSelected(true);
                service.setDownloadSource(s);
                sourceHint.setText(s.hint);
                if (onChanged != null)
                    onChanged.run();
            });
            sourceSeg.getChildren().add(b);
        }
        updateSourceHint();
        cfKeyField = new TextField(service.config().curseForgeKey);
        cfKeyField.getStyleClass().add("field");
        cfKeyField.setPromptText("CurseForge API Key（可选）");
        cfKeyField.textProperty().addListener((o, a, b) -> scheduleSave());

        VBox downloadCard = card("下载源", "download",
                sourceSeg, sourceHint,
                divider(),
                Ui.label("CurseForge API Key", "card-title"),
                cfKeyField,
                Ui.label("Modrinth 无需配置；CurseForge 官方 API 需要 Key（console.curseforge.com）。", "hint"),
                Ui.label("安装文件时 6 线程并发下载，已存在且校验通过的文件会自动跳过。", "hint"));

        // Java
        String current = "Java " + Runtime.version().feature() + "  ·  "
                + System.getProperty("java.vendor", "") + "  ·  "
                + System.getProperty("java.version", "");
        javaField = new TextField(service.config().javaPath);
        javaField.getStyleClass().add("field");
        javaField.setPromptText("留空使用启动器内置 Java");
        javaField.textProperty().addListener((o, a, b) -> scheduleSave());

        Button browseJava = new Button("浏览");
        browseJava.getStyleClass().add("btn-ghost");
        browseJava.setOnAction(e -> chooseJava());
        Button detectJava = new Button("自动检测");
        detectJava.getStyleClass().add("btn-ghost");
        detectJava.setOnAction(e -> detectJava());
        HBox javaRow = new HBox(8, javaField, browseJava, detectJava);
        HBox.setHgrow(javaField, Priority.ALWAYS);

        jvmField = new TextField(service.config().jvmArgs);
        jvmField.getStyleClass().add("field");
        jvmField.setPromptText("例如 -XX:+UseG1GC（可选）");
        jvmField.textProperty().addListener((o, a, b) -> scheduleSave());

        VBox javaCard = card("Java 环境", "coffee",
                Ui.label(current, "caption"),
                Ui.label("自定义 Java 路径", "card-title"),
                javaRow,
                Ui.label("留空即自动检测；找不到合适版本时，启动游戏前会自动下载 Temurin JRE（8 / 17 / 21）。", "hint"),
                divider(),
                Ui.label("额外 JVM 参数", "card-title"),
                jvmField);

        // 实例目录
        gameDirField = new TextField(service.gameDir().toString());
        gameDirField.getStyleClass().add("field");
        gameDirField.textProperty().addListener((o, a, b) -> scheduleSave());

        Button chooseDir = new Button("更改");
        chooseDir.getStyleClass().add("btn-ghost");
        chooseDir.setOnAction(e -> chooseGameDir());
        Button openDir = new Button("打开");
        openDir.getStyleClass().add("btn-ghost");
        openDir.setOnAction(e -> openGameDir());
        HBox dirRow = new HBox(8, gameDirField, chooseDir, openDir);
        HBox.setHgrow(gameDirField, Priority.ALWAYS);

        VBox dirCard = card("实例目录", "folder",
                dirRow,
                Ui.label("当前实例的存档、模组、资源包与截图保存在这里；修改路径不会自动移动旧文件。", "hint"));

        // 关于
        StackPane logo = new StackPane(Icons.fish(26));
        logo.getStyleClass().add("logo-mark");
        logo.setMinSize(46, 46);
        logo.setPrefSize(46, 46);
        logo.setMaxSize(46, 46);
        VBox brand = new VBox(1, Ui.label("SFish Launcher", "card-title"),
                Ui.label("v0.1.0 · 蓝白极简", "hint"));
        HBox brandRow = new HBox(12, logo, brand);
        brandRow.setAlignment(Pos.CENTER_LEFT);

        VBox aboutCard = card("关于 SFish", "sparkles",
                brandRow,
                Ui.label("一个纯 Java 实现的 Minecraft 启动器：版本下载、资源补全、离线启动。", "hint"),
                divider(),
                Ui.label("界面 JavaFX 21  ·  架构参考 HMCL  ·  视觉参考 Axolotl", "hint"),
                Ui.label("数据目录：" + service.dataDir(), "hint"));

        // 关于作者
        StackPane avatar = new StackPane(Ui.label("SF", "author-avatar-text"));
        avatar.getStyleClass().add("author-avatar");
        avatar.setMinSize(58, 58);
        avatar.setPrefSize(58, 58);
        avatar.setMaxSize(58, 58);
        VBox identity = new VBox(2,
                Ui.label("SilverFish", "author-name"),
                Ui.label("SFish 作者 · Minecraft 工具开发者", "author-role"));
        HBox authorHead = new HBox(13, avatar, identity);
        authorHead.setAlignment(Pos.CENTER_LEFT);

        Button bili = socialButton("B", "#FB7299", "哔哩哔哩",
                "space.bilibili.com/1261101062",
                "https://space.bilibili.com/1261101062");
        Button github = socialButton("GH", "#24292F", "GitHub",
                "SilverFishGold/SfishLauncher",
                "https://github.com/SilverFishGold/SfishLauncher");
        HBox socials = new HBox(10, bili, github);
        socials.setAlignment(Pos.CENTER_LEFT);

        VBox authorCard = card("关于作者", "user",
                authorHead,
                Ui.label("如果 SFish 对你有帮助，欢迎来 B 站或 GitHub 看看。", "hint"),
                socials);

        GridPane grid = new GridPane();
        grid.setHgap(16);
        grid.setVgap(16);
        ColumnConstraints c1 = new ColumnConstraints();
        c1.setPercentWidth(50);
        ColumnConstraints c2 = new ColumnConstraints();
        c2.setPercentWidth(50);
        grid.getColumnConstraints().addAll(c1, c2);
        grid.add(accountCard, 0, 0);
        grid.add(perfCard, 1, 0);
        grid.add(appearanceCard, 0, 1);
        GridPane.setColumnSpan(appearanceCard, 2);
        grid.add(downloadCard, 0, 2);
        grid.add(javaCard, 1, 2);
        grid.add(dirCard, 0, 3);
        grid.add(aboutCard, 1, 3);
        grid.add(authorCard, 0, 4);
        GridPane.setColumnSpan(authorCard, 2);
        for (Node n : grid.getChildren()) {
            GridPane.setHalignment(n, HPos.LEFT);
            GridPane.setHgrow(n, Priority.ALWAYS);
        }

        content.getChildren().addAll(header, grid);
        view = Ui.scroll(content);

        saveTimer.setOnFinished(e -> saveNow());
        service.accountProperty().addListener((o, a, b) -> updateAccountUi());
        service.currentInstanceProperty().addListener((o, a, b) -> {
            if (b != null && !b.gameDirPath(service.dataDir()).toString()
                    .equals(gameDirField.getText())) {
                loading = true;
                gameDirField.setText(b.gameDirPath(service.dataDir()).toString());
                loading = false;
            }
        });
        updateAccountUi();
        loading = false;
    }

    private void updateAccountUi() {
        Account a = service.account();
        if (a == null)
            a = Account.offline(service.config().username);
        boolean ms = a.microsoft();
        accountTitle.setText(ms ? a.name() : "本地离线档案");
        accountSubtitle.setText(ms
                ? "Minecraft 正版 · UUID " + (a.uuid().length() > 8
                        ? a.uuid().substring(0, 8) + "…" : a.uuid())
                : "存档与局域网联机时显示此名称");
        accountBadge.setText(ms ? "Microsoft" : "离线模式");
        accountBadge.getStyleClass().setAll("badge", ms ? "badge-release" : "badge-installed");
        accountAvatar.getChildren().setAll(Icons.avatar(a.name(), 44));

        offlineBox.setVisible(!ms);
        offlineBox.setManaged(!ms);
        msLoginBtn.setVisible(!ms);
        msLoginBtn.setManaged(!ms);
        msLogoutBtn.setVisible(ms);
        msLogoutBtn.setManaged(ms);

        if (!ms && !a.name().equals(nameField.getText())) {
            boolean old = loading;
            loading = true;
            nameField.setText(a.name());
            uuidLabel.setText("离线 UUID · " + OfflineAuth.offlineUuid(a.name()));
            loading = old;
        }
    }

    public Node view() {
        return view;
    }

    private void updateSourceHint() {
        Mirror.Source s = service.mirror().source();
        sourceHint.setText(s.hint);
    }

    private VBox card(String title, String icon, Node... rows) {
        HBox head = new HBox(10, Ui.iconBubble(icon, Theme.BRAND, "#EAF2FF", 34),
                Ui.label(title, "card-title"));
        head.setAlignment(Pos.CENTER_LEFT);
        VBox box = new VBox(11);
        box.getStyleClass().add("card");
        box.setPadding(new Insets(18, 20, 18, 20));
        box.getChildren().add(head);
        box.getChildren().addAll(rows);
        box.setMaxWidth(Double.MAX_VALUE);
        return box;
    }

    private Region divider() {
        Region r = new Region();
        r.getStyleClass().add("divider");
        r.setMinHeight(1);
        r.setPrefHeight(1);
        return r;
    }

    private Button socialButton(String glyph, String color, String title,
                                String subtitle, String url) {
        Label badge = new Label(glyph);
        badge.getStyleClass().add("social-badge");
        badge.setStyle("-fx-background-color: " + color + ";");
        badge.setMinSize(30, 30);
        badge.setPrefSize(30, 30);
        VBox text = new VBox(0, Ui.label(title, "social-title"),
                Ui.label(subtitle, "social-sub"));
        HBox content = new HBox(9, badge, text);
        content.setAlignment(Pos.CENTER_LEFT);
        Button b = new Button();
        b.setGraphic(content);
        b.getStyleClass().add("social-link");
        b.setOnAction(e -> {
            try {
                Desktop.getDesktop().browse(java.net.URI.create(url));
            } catch (Exception ex) {
                toast.accept("无法打开链接：" + ex.getMessage());
            }
        });
        return b;
    }

    private TextField digitField(String initial) {
        TextField f = new TextField(initial);
        f.getStyleClass().add("field");
        f.setPromptText("默认");
        f.setTextFormatter(new TextFormatter<String>(change ->
                change.getControlNewText().matches("\\d{0,5}") ? change : null));
        return f;
    }

    private void scheduleSave() {
        if (loading)
            return;
        saveTimer.playFromStart();
    }

    private static javafx.scene.paint.Color color(String value, String fallback) {
        try {
            return javafx.scene.paint.Color.web(value);
        } catch (Exception e) {
            return javafx.scene.paint.Color.web(fallback);
        }
    }

    private static String hex(javafx.scene.paint.Color c) {
        if (c == null)
            return "#2F6BFF";
        return String.format("#%02X%02X%02X",
                (int) Math.round(c.getRed() * 255),
                (int) Math.round(c.getGreen() * 255),
                (int) Math.round(c.getBlue() * 255));
    }

    private void saveNow() {
        String name = nameField.getText() == null ? "" : nameField.getText().trim();
        if (name.isEmpty())
            name = "Player";
        if (name.length() > 16)
            name = name.substring(0, 16);
        boolean microsoft = service.isMicrosoftAccount();
        if (!microsoft) {
            service.updateOfflineName(name);
        } else if (!name.equals(nameField.getText())) {
            loading = true;
            nameField.setText(name);
            loading = false;
        }

        service.config().memoryMb = (int) (Math.round(memorySlider.getValue() / 256.0) * 256);
        service.config().width = parse(widthField.getText());
        service.config().height = parse(heightField.getText());
        service.config().fullscreen = fullscreen.isSelected();
        service.config().javaPath = javaField.getText() == null ? "" : javaField.getText().trim();
        service.config().jvmArgs = jvmField.getText() == null ? "" : jvmField.getText().trim();
        service.config().accentColor = hex(accentPicker.getValue());
        service.config().backgroundColor = hex(bgPicker.getValue());
        service.config().backgroundImage = bgImageField.getText() == null
                ? "" : bgImageField.getText().trim();
        service.config().backgroundOpacity = bgOpacitySlider.getValue();
        Toggle selectedMode = modeGroup.getSelectedToggle();
        service.config().themeMode = selectedMode == null || selectedMode.getUserData() == null
                ? "light" : selectedMode.getUserData().toString();
        service.config().curseForgeKey = cfKeyField.getText() == null
                ? "" : cfKeyField.getText().trim();
        String dir = gameDirField.getText() == null ? "" : gameDirField.getText().trim();
        var inst = service.currentInstance();
        boolean unchangedAuto = inst != null && inst.gameDir().isBlank()
                && dir.equals(service.gameDir().toString());
        if (!unchangedAuto)
            service.setInstanceGameDir(dir);
        service.saveConfig();

        if (onChanged != null)
            onChanged.run();
        if (!microsoft && onNameChanged != null)
            onNameChanged.accept(name);
        if (toast != null)
            toast.accept("设置已保存");
    }

    private static int parse(String s) {
        if (s == null || s.isBlank())
            return 0;
        try {
            int v = Integer.parseInt(s.trim());
            return Math.max(0, Math.min(v, 16384));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private void detectJava() {
        Thread t = new Thread(() -> {
            var best = service.javaManager().best(17);
            javafx.application.Platform.runLater(() -> {
                if (best == null) {
                    toast.accept("未检测到可用的 Java，启动时会自动下载");
                    return;
                }
                javaField.setText(best.exe().toString());
                toast.accept("已检测到 " + best.label() + "（" + best.vendor() + "）");
            });
        }, "sfish-java-detect");
        t.setDaemon(true);
        t.start();
    }

    private void chooseJava() {
        FileChooser fc = new FileChooser();
        fc.setTitle("选择 java.exe");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("Java 可执行文件", "java.exe", "java"));
        String current = javaField.getText();
        if (current != null && !current.isBlank()) {
            File f = new File(current);
            if (f.getParentFile() != null)
                fc.setInitialDirectory(f.getParentFile());
        }
        File file = fc.showOpenDialog(owner == null ? null : owner.get());
        if (file != null) {
            javaField.setText(file.getAbsolutePath());
            saveNow();
        }
    }

    private void chooseGameDir() {
        DirectoryChooser dc = new DirectoryChooser();
        dc.setTitle("选择游戏目录");
        File current = new File(gameDirField.getText());
        if (current.isDirectory())
            dc.setInitialDirectory(current);
        File dir = dc.showDialog(owner == null ? null : owner.get());
        if (dir != null) {
            gameDirField.setText(dir.getAbsolutePath());
            saveNow();
        }
    }

    private void openGameDir() {
        try {
            Path dir = Path.of(gameDirField.getText());
            if (!Files.isDirectory(dir))
                Files.createDirectories(dir);
            if (Desktop.isDesktopSupported())
                Desktop.getDesktop().open(dir.toFile());
        } catch (Exception e) {
            toast.accept("无法打开目录：" + e.getMessage());
        }
    }

    private static double clampMemory(int mb) {
        return Math.max(1024, Math.min(8192, mb));
    }

    /** 占位，保证 StackPane 导入被使用。 */
    @SuppressWarnings("unused")
    private static StackPane unused() {
        return null;
    }
}
