package sfish.ui.pages;

import java.awt.Desktop;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import javafx.collections.ListChangeListener;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.FileChooser;
import javafx.stage.Window;
import javafx.util.StringConverter;
import sfish.core.LauncherService;
import sfish.instance.GameInstance;
import sfish.ui.Icons;
import sfish.ui.Theme;
import sfish.ui.Ui;
import sfish.util.PathUtil;
import sfish.version.VersionManifest;

/** 实例库：独立游戏目录、版本与加载器。 */
public final class InstancesPage {

    private final LauncherService service;
    private final Consumer<String> toast;
    private final Consumer<String> navigate;
    private final Window owner;
    private final StackPane view;
    private final VBox list = new VBox(10);
    private final StackPane dialogLayer = new StackPane();
    private final Label count = new Label();

    public InstancesPage(LauncherService service, Consumer<String> toast,
                         Consumer<String> navigate, Window owner) {
        this.service = service;
        this.toast = toast;
        this.navigate = navigate;
        this.owner = owner;

        Label title = Ui.title("实例库");
        Label sub = Ui.subtitle("每个实例拥有独立的存档、模组与配置；也可直接拖入 .mrpack / .zip");
        Button importBtn = Ui.button("导入整合包", "btn-ghost", "download", Theme.BRAND);
        importBtn.setOnAction(e -> importModpack());
        Button createBtn = Ui.button("新建实例", "btn-primary", "box",
                javafx.scene.paint.Color.WHITE);
        createBtn.setOnAction(e -> showForm(null));

        count.getStyleClass().add("caption");
        HBox actions = new HBox(9, count, importBtn, createBtn);
        actions.setAlignment(Pos.CENTER_RIGHT);
        HBox header = new HBox(12, new VBox(3, title, sub), Ui.grow(), actions);
        header.setAlignment(Pos.CENTER_LEFT);

        ScrollPane scroll = Ui.scroll(list);
        VBox.setVgrow(scroll, Priority.ALWAYS);
        VBox content = new VBox(16, header, scroll);
        content.setPadding(new Insets(24, 26, 20, 26));

        dialogLayer.setVisible(false);
        dialogLayer.setManaged(false);
        dialogLayer.getStyleClass().add("log-scrim");
        view = new StackPane(content, dialogLayer);

        service.instances().addListener((ListChangeListener<GameInstance>) c -> rebuild());
        service.currentInstanceProperty().addListener((o, a, b) -> rebuild());
        service.installed().addListener((ListChangeListener<String>) c -> rebuild());
        rebuild();
    }

    public Node view() {
        return view;
    }

    public void onShow() {
        rebuild();
    }

    private void rebuild() {
        list.getChildren().clear();
        count.setText(service.instances().size() + " 个实例");
        for (GameInstance i : service.instances())
            list.getChildren().add(card(i));
        if (service.instances().isEmpty()) {
            VBox empty = new VBox(10,
                    Ui.iconBubble("box", Theme.BRAND, "#EAF2FF", 46),
                    Ui.label("还没有实例", "empty-title"),
                    Ui.label("新建一个实例，或导入整合包开始", "empty-sub"));
            empty.setAlignment(Pos.CENTER);
            empty.setPadding(new Insets(60));
            list.getChildren().add(empty);
        }
    }

    private Node card(GameInstance inst) {
        boolean current = inst == service.currentInstance();
        StackPane icon = new StackPane(Ui.label(initial(inst.name()), "instance-initial"));
        icon.setMinSize(54, 54);
        icon.setPrefSize(54, 54);
        icon.setMaxSize(54, 54);
        icon.getStyleClass().add("instance-icon");
        icon.setStyle(current
                ? "-fx-background-color: linear-gradient(to bottom right, #2F6BFF, #6FA8FF);"
                : "-fx-background-color: #EAF2FF;");

        Label name = Ui.label(inst.name(), "instance-name");
        Label version = Ui.label(inst.versionId() == null || inst.versionId().isBlank()
                ? "未选择版本" : inst.versionId(), "version-meta");
        Label loader = Ui.badge(inst.loader() == null || inst.loader().isBlank()
                ? "原版" : inst.loader(), "badge-installed");
        HBox meta = new HBox(7, version, loader);
        if (inst.isolated())
            meta.getChildren().add(Ui.badge("版本隔离", "badge-installed"));
        meta.setAlignment(Pos.CENTER_LEFT);
        Label dir = Ui.label(inst.gameDirPath(service.dataDir()).toString(), "hint");
        dir.setMaxWidth(520);
        VBox text = new VBox(3, name, meta, dir);
        HBox.setHgrow(text, Priority.ALWAYS);

        Button launch = Ui.button("启动", "btn-primary", "play", javafx.scene.paint.Color.WHITE);
        launch.setDisable(inst.versionId() == null || inst.versionId().isBlank());
        launch.setOnAction(e -> launch(inst));
        Button manage = Ui.iconButton("layers", "管理模组/材质包/光影/存档", Theme.INK_2, "");
        manage.setOnAction(e -> showContentManager(inst, "mods"));
        Button open = Ui.iconButton("folder", "打开实例目录", Theme.INK_2, "");
        open.setOnAction(e -> openDir(inst));
        Button edit = Ui.iconButton("sliders", "编辑实例", Theme.INK_2, "");
        edit.setOnAction(e -> showForm(inst));
        Button delete = Ui.iconButton("trash", "删除实例", Theme.INK_2, "");
        delete.setOnAction(e -> delete(inst));

        HBox buttons = new HBox(6, launch, manage, open, edit, delete);
        buttons.setAlignment(Pos.CENTER_RIGHT);

        HBox card = new HBox(14, icon, text, buttons);
        card.getStyleClass().add("instance-card");
        if (current)
            card.getStyleClass().add("current");
        card.setAlignment(Pos.CENTER_LEFT);
        card.setOnMouseClicked(e -> service.selectInstance(inst));
        return card;
    }

    private void launch(GameInstance inst) {
        if (inst.versionId() == null || inst.versionId().isBlank()) {
            toast.accept("请先为该实例选择并安装一个版本");
            return;
        }
        if (!service.isInstalled(inst.versionId())) {
            toast.accept("该实例的版本尚未安装：" + inst.versionId());
            navigate.accept("download");
            return;
        }
        service.selectInstance(inst);
        service.launch(inst.versionId());
    }

    private void openDir(GameInstance inst) {
        try {
            Path dir = inst.gameDirPath(service.dataDir());
            Files.createDirectories(dir);
            if (Desktop.isDesktopSupported())
                Desktop.getDesktop().open(dir.toFile());
        } catch (Exception e) {
            toast.accept("无法打开目录：" + e.getMessage());
        }
    }

    private void delete(GameInstance inst) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION,
                "删除实例「" + inst.name() + "」？\n实例配置会被删除，自定义目录中的存档保留。",
                ButtonType.OK, ButtonType.CANCEL);
        alert.initOwner(owner);
        alert.setHeaderText("删除实例");
        alert.showAndWait().ifPresent(bt -> {
            if (bt == ButtonType.OK) {
                service.deleteInstance(inst);
                toast.accept("实例已删除");
            }
        });
    }

    private void importModpack() {
        FileChooser fc = new FileChooser();
        fc.setTitle("导入整合包");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter(
                "整合包 (*.mrpack, *.zip)", "*.mrpack", "*.zip"));
        java.io.File f = fc.showOpenDialog(owner);
        if (f != null)
            service.importModpack(f.toPath());
    }

    private void showForm(GameInstance edit) {
        boolean isEdit = edit != null;
        TextField name = new TextField(isEdit ? edit.name() : "新实例");
        name.getStyleClass().add("field");
        name.setPromptText("实例名称");

        ComboBox<VersionManifest.Entry> version = new ComboBox<>();
        version.getItems().setAll(service.catalog());
        version.getStyleClass().add("combo");
        version.setMaxWidth(Double.MAX_VALUE);
        version.setConverter(new StringConverter<>() {
            @Override
            public String toString(VersionManifest.Entry e) {
                return e == null ? "" : e.id;
            }

            @Override
            public VersionManifest.Entry fromString(String s) {
                return null;
            }
        });
        String selectedId = isEdit ? edit.versionId()
                : (service.selectedProperty().get() == null ? "" : service.selectedProperty().get().id);
        VersionManifest.Entry selected = null;
        for (VersionManifest.Entry e : version.getItems())
            if (e.id.equals(selectedId))
                selected = e;
        version.getSelectionModel().select(selected);

        TextField gameDir = new TextField(isEdit
                ? edit.gameDirPath(service.dataDir()).toString() : "");
        String originalPath = gameDir.getText();
        boolean keepDefaultDir = isEdit && edit.gameDir().isBlank();
        gameDir.getStyleClass().add("field");
        gameDir.setPromptText("留空使用 data/instances/<id>/game");
        Button browse = new Button("浏览");
        browse.getStyleClass().add("btn-ghost");
        browse.setOnAction(e -> {
            DirectoryChooser dc = new DirectoryChooser();
            dc.setTitle("选择实例目录");
            java.io.File d = dc.showDialog(owner);
            if (d != null)
                gameDir.setText(d.getAbsolutePath());
        });
        HBox dirRow = new HBox(8, gameDir, browse);
        HBox.setHgrow(gameDir, Priority.ALWAYS);

        CheckBox isolated = new CheckBox("版本隔离（每个游戏版本独立 mods / saves）");
        isolated.setSelected(isEdit ? edit.isolated() : true);

        Label title = Ui.label(isEdit ? "编辑实例" : "新建实例", "section-title");
        Button cancel = new Button("取消");
        cancel.getStyleClass().add("btn-text");
        cancel.setOnAction(e -> hideDialog());
        Button save = Ui.button(isEdit ? "保存" : "创建", "btn-primary",

                null, Theme.BRAND);
        save.setOnAction(e -> {
            String n = name.getText() == null ? "" : name.getText().trim();
            if (n.isEmpty())
                n = "新实例";
            VersionManifest.Entry ve = version.getValue();
            String vid = ve == null ? "" : ve.id;
            Path dir = gameDir.getText() == null || gameDir.getText().isBlank()
                    ? null : Path.of(gameDir.getText().trim());
            if (keepDefaultDir && dir != null && originalPath.equals(gameDir.getText().trim()))
                dir = null;
            boolean useIsolation = isolated.isSelected() && dir == null;
            try {
                if (isEdit) {
                    service.updateInstance(edit, n, dir);
                    edit.setIsolated(useIsolation);
                    if (!vid.isBlank() && !vid.equals(edit.versionId())) {
                        edit.setVersionId(vid);
                        edit.setLoader(sfish.instance.InstanceStore.loaderLabel(vid));
                    }
                    service.saveInstance(edit);
                } else {
                    service.createInstance(n, vid, dir, useIsolation);
                }
                hideDialog();
                toast.accept(isEdit ? "实例已更新" : "实例已创建");
            } catch (Exception ex) {
                toast.accept("保存实例失败：" + ex.getMessage());
            }
        });

        VBox card = new VBox(12, title,
                Ui.label("实例名称", "card-title"), name,
                Ui.label("游戏版本", "card-title"), version,
                Ui.label("实例目录（可选）", "card-title"), dirRow,
                isolated,
                Ui.label("版本隔离开启时，路径为 data/instances/<id>/versions/<版本>/game；"
                        + "每个版本拥有独立 mods、saves、config。填写自定义目录时以自定义目录优先。", "hint"),
                new HBox(10, Ui.grow(), cancel, save));
        card.getStyleClass().add("card");
        card.setPadding(new Insets(22, 24, 20, 24));
        card.setMaxWidth(520);
        card.setMaxHeight(Region.USE_PREF_SIZE);
        StackPane.setAlignment(card, Pos.CENTER);
        dialogLayer.getChildren().setAll(card);
        dialogLayer.setVisible(true);
        dialogLayer.setManaged(true);
        dialogLayer.toFront();
    }

    // ---------- 实例内容管理 ----------

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private void showContentManager(GameInstance inst, String initialTab) {
        Path game = inst.gameDirPath(service.dataDir());
        Label title = Ui.label("内容管理 · " + inst.name(), "section-title");
        Label path = Ui.label(game.toString(), "hint");
        Button close = Ui.iconButton("x", "关闭", Theme.INK_2, "");
        close.setOnAction(e -> hideDialog());
        VBox heading = new VBox(2, title, path);
        HBox header = new HBox(8, heading, Ui.grow(), close);
        header.setAlignment(Pos.CENTER_LEFT);

        ToggleGroup tabs = new ToggleGroup();
        ToggleButton mods = tab("模组", "mods", tabs);
        ToggleButton packs = tab("材质包", "resourcepacks", tabs);
        ToggleButton shaders = tab("光影", "shaderpacks", tabs);
        ToggleButton saves = tab("存档", "saves", tabs);
        HBox tabBar = new HBox(6, mods, packs, shaders, saves);

        StackPane body = new StackPane();
        body.setMinHeight(360);
        VBox.setVgrow(body, Priority.ALWAYS);
        Consumer<String> choose = key -> {
            ToggleButton active = switch (key) {
                case "resourcepacks" -> packs;
                case "shaderpacks" -> shaders;
                case "saves" -> saves;
                default -> mods;
            };
            active.setSelected(true);
            body.getChildren().setAll(contentView(inst, key));
        };
        tabs.selectedToggleProperty().addListener((o, a, b) -> {
            if (b != null)
                choose.accept((String) b.getUserData());
        });

        Button openDir = Ui.button("打开实例目录", "btn-ghost", "folder", Theme.BRAND);
        openDir.setOnAction(e -> openPath(game));
        HBox footer = new HBox(8, Ui.label("删除操作不可撤销", "hint"), Ui.grow(), openDir);
        footer.setAlignment(Pos.CENTER_LEFT);

        VBox card = new VBox(12, header, tabBar, body, footer);
        card.getStyleClass().add("card");
        card.setPadding(new Insets(20, 22, 18, 22));
        card.setPrefWidth(860);
        card.setMaxWidth(900);
        card.setPrefHeight(560);
        StackPane.setAlignment(card, Pos.CENTER);
        dialogLayer.getChildren().setAll(card);
        dialogLayer.setVisible(true);
        dialogLayer.setManaged(true);
        dialogLayer.toFront();
        choose.accept(initialTab);
    }

    private ToggleButton tab(String text, String key, ToggleGroup group) {
        ToggleButton b = new ToggleButton(text);
        b.getStyleClass().add("source-tab");
        b.setUserData(key);
        b.setToggleGroup(group);
        return b;
    }

    private Node contentView(GameInstance inst, String kind) {
        Path dir = inst.gameDirPath(service.dataDir()).resolve(kind);
        VBox rows = new VBox(6);
        try {
            Files.createDirectories(dir);
            List<Path> items;
            try (Stream<Path> stream = Files.list(dir)) {
                items = stream
                        .filter(p -> "saves".equals(kind) ? Files.isDirectory(p) : Files.isRegularFile(p))
                        .filter(p -> "saves".equals(kind) || isContentFile(p))
                        .sorted(Comparator.comparing(p -> p.getFileName().toString().toLowerCase()))
                        .toList();
            }
            if (items.isEmpty()) {
                VBox empty = new VBox(6,
                        Ui.label("这里还是空的", "empty-title"),
                        Ui.label("可以启动游戏安装，或把文件放入对应目录", "empty-sub"));
                empty.setAlignment(Pos.CENTER);
                empty.setPadding(new Insets(50));
                return empty;
            }
            for (Path p : items)
                rows.getChildren().add(contentRow(inst, kind, p));
        } catch (Exception e) {
            return Ui.label("读取失败：" + e.getMessage(), "hint");
        }
        return Ui.scroll(rows);
    }

    private boolean isContentFile(Path p) {
        String n = p.getFileName().toString().toLowerCase();
        return n.endsWith(".jar") || n.endsWith(".zip") || n.endsWith(".disabled");
    }

    private Node contentRow(GameInstance inst, String kind, Path p) {
        String raw = p.getFileName().toString();
        boolean disabled = raw.endsWith(".disabled");
        String display = disabled ? raw.substring(0, raw.length() - ".disabled".length()) : raw;
        Label name = Ui.label(display, "version-id");
        String size;
        try {
            size = Files.isDirectory(p) ? "存档" : PathUtil.humanSize(Files.size(p));
        } catch (IOException e) {
            size = "";
        }
        String time = "";
        try {
            time = TIME.format(Instant.ofEpochMilli(Files.getLastModifiedTime(p).toMillis())
                    .atZone(ZoneId.systemDefault()));
        } catch (IOException ignored) {
        }
        Label meta = Ui.label(size + (time.isBlank() ? "" : " · " + time), "version-meta");
        VBox text = new VBox(2, name, meta);
        HBox.setHgrow(text, Priority.ALWAYS);

        HBox actions = new HBox(5);
        if ("saves".equals(kind)) {
            Button backup = Ui.button("备份", "btn-ghost", "download", Theme.BRAND);
            backup.setOnAction(e -> {
                try {
                    Path zip = backupSave(inst, p);
                    toast.accept("已备份：" + zip);
                    showContentManager(inst, kind);
                } catch (Exception ex) {
                    toast.accept("备份失败：" + ex.getMessage());
                }
            });
            actions.getChildren().add(backup);
        }
        if ("mods".equals(kind)) {
            Button toggle = new Button(disabled ? "启用" : "禁用");
            toggle.getStyleClass().add("btn-ghost");
            toggle.setOnAction(e -> {
                try {
                    String targetName = disabled
                            ? raw.substring(0, raw.length() - ".disabled".length()) : raw + ".disabled";
                    Files.move(p, p.resolveSibling(targetName));
                    showContentManager(inst, kind);
                } catch (Exception ex) {
                    toast.accept("操作失败：" + ex.getMessage());
                }
            });
            actions.getChildren().add(toggle);
        }
        Button open = Ui.iconButton("folder", "打开", Theme.INK_2, "");
        open.setOnAction(e -> openPath(p));
        Button del = Ui.iconButton("trash", "删除", Theme.INK_2, "");
        del.setOnAction(e -> confirmDelete(kind, p, inst));
        actions.getChildren().addAll(open, del);

        HBox row = new HBox(10, text, actions);
        row.getStyleClass().add("version-row");
        row.setAlignment(Pos.CENTER_LEFT);
        row.setPadding(new Insets(8, 10, 8, 10));
        return row;
    }

    private void confirmDelete(String kind, Path p, GameInstance inst) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION,
                "删除「" + p.getFileName() + "」？此操作不可撤销。",
                ButtonType.OK, ButtonType.CANCEL);
        alert.initOwner(owner);
        alert.setHeaderText("删除内容");
        alert.showAndWait().ifPresent(bt -> {
            if (bt != ButtonType.OK)
                return;
            try (Stream<Path> walk = Files.walk(p)) {
                walk.sorted(Comparator.reverseOrder()).forEach(x -> {
                    try {
                        Files.deleteIfExists(x);
                    } catch (IOException ignored) {
                    }
                });
                toast.accept("已删除");
                showContentManager(inst, kind);
            } catch (IOException e) {
                toast.accept("删除失败：" + e.getMessage());
            }
        });
    }

    private Path backupSave(GameInstance inst, Path save) throws IOException {
        Path backups = service.dataDir().resolve("backups").resolve(inst.id());
        Files.createDirectories(backups);
        String name = save.getFileName().toString().replaceAll("[\\\\/:*?\"<>|]", "_");
        Path zip = backups.resolve(name + "-"
                + DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").format(java.time.LocalDateTime.now())
                + ".zip");
        try (OutputStream out = Files.newOutputStream(zip);
             ZipOutputStream zos = new ZipOutputStream(out);
             Stream<Path> walk = Files.walk(save)) {
            for (Path p : walk.toList()) {
                if (Files.isDirectory(p))
                    continue;
                String entry = save.relativize(p).toString().replace('\\', '/');
                zos.putNextEntry(new ZipEntry(entry));
                Files.copy(p, zos);
                zos.closeEntry();
            }
        }
        return zip;
    }

    private void openPath(Path p) {
        try {
            if (Desktop.isDesktopSupported())
                Desktop.getDesktop().open(p.toFile());
        } catch (Exception e) {
            toast.accept("无法打开：" + e.getMessage());
        }
    }

    private void hideDialog() {
        dialogLayer.setVisible(false);
        dialogLayer.setManaged(false);
        dialogLayer.getChildren().clear();
    }

    private static String initial(String name) {
        return name == null || name.isBlank() ? "S" : name.substring(0, 1).toUpperCase();
    }
}
