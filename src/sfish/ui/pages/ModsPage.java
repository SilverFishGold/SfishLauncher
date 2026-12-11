package sfish.ui.pages;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

import javafx.animation.FadeTransition;
import javafx.animation.TranslateTransition;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;
import javafx.util.Duration;
import sfish.content.ContentService;
import sfish.content.ContentSource;
import sfish.content.ContentType;
import sfish.content.Project;
import sfish.content.ProjectVersion;
import sfish.core.LauncherService;
import sfish.instance.GameInstance;
import sfish.ui.Theme;
import sfish.ui.Ui;

/** 模组下载：按当前实例的游戏版本 + 加载器检索，而不是拿加载器版本号去搜。 */
public final class ModsPage {

    private final LauncherService launcher;
    private final ContentService content;
    private final Consumer<String> toast;
    private final StackPane view;
    private final TextField searchField = new TextField();
    private final ComboBox<String> loaderBox = new ComboBox<>();
    private final ListView<Project> list = new ListView<>();
    private final Label gameLabel = Ui.label("", "caption");
    private final Label status = Ui.label("", "caption");
    private final Label title = Ui.label("选择一个模组", "detail-title");
    private final Label author = Ui.label("", "version-meta");
    private final Label desc = Ui.label("", "hint");
    private final Label downloads = Ui.label("", "caption");
    private final ComboBox<ProjectVersion> versionBox = new ComboBox<>();
    private final Label dest = Ui.label("", "hint");
    private final Button download = new Button("下载到 mods");
    private final ProgressBar progress = new ProgressBar(0);
    private final Label progressText = Ui.label("", "caption");
    private final Map<String, Image> covers = new HashMap<>();
    private VBox detailCard;
    private ContentSource source = ContentSource.MODRINTH;
    private boolean syncing;
    private String lastVersion = "";
    private static final int PAGE_SIZE = 15;
    private int page;
    private final Label pageLabel = Ui.label("第 1 页", "caption");
    private final Button prevPage = Ui.iconButton("chevron", "上一页", Theme.INK_2, "");
    private final Button nextPage = Ui.iconButton("chevron", "下一页", Theme.INK_2, "");
    private final ObservableList<PendingMod> pending = FXCollections.observableArrayList();
    private final VBox pendingItems = new VBox(2);
    private final javafx.scene.control.ScrollPane pendingScroll =
            new javafx.scene.control.ScrollPane(pendingItems);
    private final Label pendingTitle = Ui.label("待下载 0", "card-title");
    private final Button downloadAll = new Button("全部下载");
    private Project pendingProject;
    private int pendingResolving;

    private record PendingMod(Project project, ProjectVersion version) {
    }

    public ModsPage(LauncherService launcher, ContentService content, Consumer<String> toast) {
        this.launcher = launcher;
        this.content = content;
        this.toast = toast;

        Label head = Ui.title("模组下载");
        Label sub = Ui.subtitle("Modrinth / CurseForge，按当前实例的游戏版本与加载器筛选");
        HBox header = new HBox(12, new VBox(3, head, sub), Ui.grow(), gameLabel);
        header.setAlignment(Pos.CENTER_LEFT);

        searchField.getStyleClass().add("field");
        searchField.setPromptText("搜索模组，例如 sodium / JEI");
        searchField.setOnAction(e -> resetSearch());
        Button searchBtn = Ui.button("搜索", "btn-primary", "search",
                javafx.scene.paint.Color.WHITE);
        searchBtn.setOnAction(e -> resetSearch());

        ToggleGroup sourceGroup = new ToggleGroup();
        ToggleButton modrinth = sourceButton("Modrinth", ContentSource.MODRINTH, sourceGroup);
        ToggleButton curse = sourceButton("CurseForge", ContentSource.CURSEFORGE, sourceGroup);
        modrinth.setSelected(true);

        loaderBox.getItems().addAll("全部加载器", "Fabric", "Forge", "NeoForge", "Quilt");
        loaderBox.getStyleClass().add("combo");
        loaderBox.setPrefWidth(125);
        loaderBox.valueProperty().addListener((o, a, b) -> resetSearch());

        HBox row = new HBox(8, searchField, searchBtn);
        row.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(searchField, Priority.ALWAYS);
        searchField.setMinWidth(0);
        searchBtn.setMinWidth(72);

        HBox filters = new HBox(9, modrinth, curse, loaderBox, Ui.grow(), status);
        filters.setAlignment(Pos.CENTER_LEFT);
        status.setMaxWidth(220);

        list.getStyleClass().add("version-list");
        list.setCellFactory(lv -> new Cell());
        list.getSelectionModel().selectedItemProperty().addListener((o, a, b) -> {
            if (!syncing && b != null)
                content.select(b, loader());
        });
        list.setMinWidth(0);
        list.setPrefWidth(0);
        list.setMaxWidth(Double.MAX_VALUE);
        VBox.setVgrow(list, Priority.ALWAYS);

        pendingScroll.setFitToWidth(true);
        pendingScroll.setHbarPolicy(javafx.scene.control.ScrollPane.ScrollBarPolicy.NEVER);
        pendingScroll.setVbarPolicy(javafx.scene.control.ScrollPane.ScrollBarPolicy.AS_NEEDED);
        pendingScroll.setPrefViewportHeight(46);
        pendingScroll.setMinHeight(46);
        pendingScroll.setMaxHeight(68);
        pendingScroll.getStyleClass().add("pending-list");
        pendingScroll.setStyle("-fx-background: transparent; -fx-background-color: transparent;");
        Button clearPending = Ui.button("清空", "btn-ghost", null, Theme.INK_2);
        clearPending.setStyle("-fx-padding: 4 9; -fx-font-size: 11px;");
        clearPending.setOnAction(e -> {
            pending.clear();
            updatePendingTitle();
        });
        downloadAll.getStyleClass().add("btn-primary");
        downloadAll.setStyle("-fx-padding: 4 10; -fx-font-size: 11px;");
        downloadAll.setGraphic(sfish.ui.Icons.icon("download", 12,
                javafx.scene.paint.Color.WHITE));
        downloadAll.setOnAction(e -> startPending());
        HBox pendingHeader = new HBox(6, pendingTitle, Ui.grow(), clearPending, downloadAll);
        pendingHeader.setAlignment(Pos.CENTER_LEFT);
        VBox pendingBox = new VBox(3, pendingHeader, pendingScroll);
        pendingBox.getStyleClass().add("pending-box");
        pendingBox.setPadding(new Insets(5, 8, 5, 8));
        pending.addListener((ListChangeListener<PendingMod>) c -> {
            updatePendingTitle();
            rebuildPending();
            list.refresh();
        });
        pendingScroll.setVisible(false);
        pendingScroll.setManaged(false);
        updatePendingTitle();

        VBox left = new VBox(9, row, filters, list, pendingBox,
                new HBox(8, prevPage, pageLabel, nextPage));
        HBox pager = (HBox) left.getChildren().get(left.getChildren().size() - 1);
        pager.setAlignment(Pos.CENTER_RIGHT);
        prevPage.setRotate(180);
        prevPage.setOnAction(e -> {
            if (page > 0) {
                page--;
                search();
            }
        });
        nextPage.setOnAction(e -> {
            page++;
            search();
        });
        left.getStyleClass().add("card");
        left.setPadding(new Insets(15));
        left.setMinWidth(0);
        left.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(left, Priority.ALWAYS);

        desc.setWrapText(true);
        desc.setMaxHeight(110);

        versionBox.getStyleClass().add("combo");
        versionBox.setMaxWidth(Double.MAX_VALUE);
        versionBox.setConverter(new StringConverter<>() {
            @Override
            public String toString(ProjectVersion v) {
                return v == null ? "" : versionLabel(v);
            }

            @Override
            public ProjectVersion fromString(String s) {
                return null;
            }
        });
        versionBox.valueProperty().addListener((o, a, b) -> {
            content.selectedVersionProperty().set(b);
            updateDownloadText();
        });

        download.getStyleClass().add("btn-primary");
        download.setMaxWidth(Double.MAX_VALUE);
        download.setOnAction(e -> {
            Project p = content.selectedProperty().get();
            ProjectVersion v = versionBox.getValue();
            if (p == null || v == null)
                return;
            download.setDisable(true);
            download.setText("检测前置…");
            content.resolveDependencies(p, v, loader(), deps -> {
                // 先排队前置，再排队主模组。
                for (ContentService.ResolvedDependency dep : deps)
                    content.download(dep.project(), dep.version(), toast);
                content.download(p, v, toast);
                download.setDisable(false);
                updateDownloadText();
                if (!deps.isEmpty())
                    toast.accept("已自动加入 " + deps.size() + " 个前置模组");
            }, error -> {
                content.download(p, v, toast);
                download.setDisable(false);
                updateDownloadText();
                toast.accept("前置检测失败，已直接下载：" + error);
            });
        });
        progress.setMaxWidth(Double.MAX_VALUE);

        detailCard = new VBox(10,
                Ui.label("模组详情", "section-title"),
                title, author, desc, downloads,
                Ui.label("选择文件版本", "card-title"),
                versionBox,
                dest, progress, progressText, download);
        detailCard.getStyleClass().add("card");
        detailCard.setPadding(new Insets(20));
        detailCard.setPrefWidth(340);
        detailCard.setMinWidth(320);
        detailCard.setMaxWidth(340);
        HBox.setHgrow(detailCard, Priority.NEVER);
        title.setWrapText(true);

        HBox body = new HBox(16, left, detailCard);
        HBox.setHgrow(left, Priority.ALWAYS);
        VBox root = new VBox(16, header, body);
        root.setPadding(new Insets(24, 26, 20, 26));
        view = new StackPane(root);

        content.results().addListener((ListChangeListener<Project>) c -> {
            syncing = true;
            list.getItems().setAll(content.results());
            if (!content.results().isEmpty())
                list.getSelectionModel().select(0);
            syncing = false;
            pageLabel.setText("第 " + (page + 1) + " 页");
            prevPage.setDisable(page == 0);
            nextPage.setDisable(content.results().size() < PAGE_SIZE);
        });
        prevPage.setDisable(true);
        nextPage.setDisable(true);
        content.versions().addListener((ListChangeListener<ProjectVersion>) c -> {
            versionBox.getItems().setAll(content.versions());
            if (!content.versions().isEmpty())
                versionBox.getSelectionModel().selectFirst();
            updateDownloadText();
            Project target = pendingProject;
            if (target != null && content.selectedProperty().get() == target
                    && !content.versions().isEmpty()) {
                pendingProject = null;
                addPendingWithDeps(target, content.versions().get(0));
            }
        });
        content.selectedProperty().addListener((o, a, b) -> showDetail(b));
        content.statusProperty().addListener((o, a, b) -> status.setText(b == null ? "" : b));
        content.progressProperty().addListener((o, a, b) ->
                progress.setProgress(b.doubleValue() < 0 ? ProgressBar.INDETERMINATE_PROGRESS
                        : b.doubleValue()));
        content.progressTextProperty().addListener((o, a, b) ->
                progressText.setText(b == null ? "" : b));
        content.downloadingProperty().addListener((o, a, b) -> updateDownloadText());
        content.selectedVersionProperty().addListener((o, a, b) -> updateDownloadText());
        launcher.currentInstanceProperty().addListener((o, a, b) -> refreshInstance());
        refreshInstance();
    }

    public Node view() {
        return view;
    }

    public void onShow() {
        refreshInstance();
        lastVersion = content.gameVersion();
        page = 0;
        search();
    }

    private ToggleButton sourceButton(String text, ContentSource src, ToggleGroup group) {
        ToggleButton b = new ToggleButton(text);
        b.getStyleClass().add("source-tab");
        b.setToggleGroup(group);
        b.setUserData(src);
        b.setOnAction(e -> {
            if (src == ContentSource.CURSEFORGE
                    && (launcher.config().curseForgeKey == null
                            || launcher.config().curseForgeKey.isBlank()))
                toast.accept("未配置 CurseForge Key，将回退 Modrinth 结果");
            source = src;
            content.setSource(src);
            resetSearch();
        });
        return b;
    }

    private void refreshInstance() {
        GameInstance inst = launcher.currentInstance();
        String loader = inst == null ? "" : switch (inst.loader()) {
            case "Fabric" -> "fabric";
            case "Forge" -> "forge";
            case "Quilt" -> "quilt";
            case "NeoForge" -> "neoforge";
            default -> "";
        };
        String label = switch (loader) {
            case "fabric" -> "Fabric";
            case "forge" -> "Forge";
            case "quilt" -> "Quilt";
            case "neoforge" -> "NeoForge";
            default -> "全部加载器";
        };
        syncing = true;
        loaderBox.setValue(label);
        syncing = false;
        gameLabel.setText("游戏版本：" + (inst == null || inst.versionId().isBlank()
                ? "未选择" : content.gameVersion()) + " · " + label);
        dest.setText("下载位置：" + launcher.gameDir().resolve("mods"));
    }

    private String loader() {
        return switch (loaderBox.getValue() == null ? "" : loaderBox.getValue()) {
            case "Fabric" -> "fabric";
            case "Forge" -> "forge";
            case "Quilt" -> "quilt";
            case "NeoForge" -> "neoforge";
            default -> "";
        };
    }

    private void resetSearch() {
        page = 0;
        search();
    }

    private void search() {
        if (syncing)
            return;
        lastVersion = content.gameVersion();
        content.search(ContentType.MOD, searchField.getText(), loader(),
                page * PAGE_SIZE, PAGE_SIZE);
    }

    private void showDetail(Project p) {
        if (p == null) {
            title.setText("选择一个模组");
            author.setText("");
            desc.setText("");
            downloads.setText("");
            updateDownloadText();
            return;
        }
        title.setText(p.title());
        author.setText((p.author() == null ? "" : p.author())
                + (p.source() == ContentSource.CURSEFORGE ? " · CurseForge" : " · Modrinth"));
        desc.setText(p.description() == null ? "" : p.description());
        downloads.setText(p.downloads() > 0 ? "下载量 " + p.downloads() : "");
        updateDownloadText();
        animateDetail();
    }

    private void updateDownloadText() {
        Project p = content.selectedProperty().get();
        ProjectVersion v = versionBox.getValue();
        boolean installed = isInstalled(v);
        download.setDisable(p == null || v == null);
        download.setText(installed ? "已安装 · 重新下载" : "下载到 mods");
        dest.setText("下载位置：" + launcher.gameDir().resolve("mods")
                + (installed ? "（已安装）" : ""));
    }

    private void updatePendingTitle() {
        pendingTitle.setText("待下载 " + pending.size()
                + (pendingResolving > 0 ? " · 检测前置…" : ""));
        boolean empty = pending.isEmpty();
        pendingScroll.setVisible(!empty);
        pendingScroll.setManaged(!empty);
        downloadAll.setDisable(empty || pendingResolving > 0);
    }

    private void rebuildPending() {
        pendingItems.getChildren().clear();
        for (PendingMod item : pending) {
            StackPane icon = new StackPane();
            icon.setMinSize(26, 26);
            icon.setPrefSize(26, 26);
            icon.setMaxSize(26, 26);
            icon.getStyleClass().add("content-icon");
            ImageView cover = new ImageView();
            cover.setFitWidth(26);
            cover.setFitHeight(26);
            cover.setPreserveRatio(true);
            cover.setSmooth(true);
            Label fallback = new Label();
            fallback.getStyleClass().add("content-initial");
            icon.getChildren().addAll(cover, fallback);
            Image image = cover(item.project().iconUrl());
            if (image != null && !image.isError()) {
                cover.setImage(image);
                fallback.setVisible(false);
            } else {
                String t = item.project().title();
                fallback.setText(t == null || t.isBlank() ? "M" : t.substring(0, 1).toUpperCase());
            }
            Label name = new Label(item.project().title());
            name.getStyleClass().add("version-id");
            Label meta = new Label(item.version().fileName());
            meta.getStyleClass().add("version-meta");
            VBox text = new VBox(0, name, meta);
            text.setMinWidth(0);
            Button remove = new Button("×");
            remove.getStyleClass().add("icon-btn");
            remove.setStyle("-fx-padding: 0; -fx-font-size: 14px;");
            remove.setMinSize(22, 22);
            remove.setPrefSize(22, 22);
            remove.setOnAction(e -> pending.remove(item));
            HBox row = new HBox(7, icon, text, Ui.grow(), remove);
            row.setAlignment(Pos.CENTER_LEFT);
            row.setPadding(new Insets(1, 2, 1, 2));
            pendingItems.getChildren().add(row);
        }
    }

    private boolean pendingContains(Project p) {
        if (p == null)
            return false;
        for (PendingMod item : pending)
            if (item.project().id().equals(p.id()))
                return true;
        return false;
    }

    private boolean addPending(Project p, ProjectVersion v) {
        if (p == null || v == null || v.url() == null)
            return false;
        for (PendingMod item : pending)
            if (item.project().id().equals(p.id()) && item.version().id().equals(v.id()))
                return false;
        pending.add(new PendingMod(p, v));
        return true;
    }

    private void togglePending(Project p) {
        if (pendingContains(p)) {
            pending.removeIf(item -> item.project().id().equals(p.id()));
            toast.accept("已移出待下载");
            return;
        }
        if (content.selectedProperty().get() == p && versionBox.getValue() != null) {
            addPendingWithDeps(p, versionBox.getValue());
            return;
        }
        pendingProject = p;
        content.select(p, loader());
        toast.accept("正在读取版本…");
    }

    private void addPendingWithDeps(Project p, ProjectVersion v) {
        boolean added = addPending(p, v);
        if (added)
            toast.accept("已加入待下载：" + p.title());
        pendingResolving++;
        updatePendingTitle();
        content.resolveDependencies(p, v, loader(), deps -> {
            int count = 0;
            for (ContentService.ResolvedDependency dep : deps)
                if (addPending(dep.project(), dep.version()))
                    count++;
            pendingResolving = Math.max(0, pendingResolving - 1);
            updatePendingTitle();
            if (count > 0)
                toast.accept("已自动加入 " + count + " 个前置模组");
        }, error -> {
            pendingResolving = Math.max(0, pendingResolving - 1);
            updatePendingTitle();
            toast.accept("前置检测失败：" + error);
        });
    }

    private void startPending() {
        if (pending.isEmpty() || pendingResolving > 0)
            return;
        var jobs = java.util.List.copyOf(pending);
        pending.clear();
        for (PendingMod item : jobs)
            content.download(item.project(), item.version(), toast);
        toast.accept("开始下载 " + jobs.size() + " 个文件");
    }

    private boolean isInstalled(ProjectVersion v) {
        if (v == null || v.fileName() == null || v.fileName().isBlank())
            return false;
        Path file = launcher.gameDir().resolve("mods").resolve(v.fileName());
        return Files.isRegularFile(file);
    }

    private String versionLabel(ProjectVersion v) {
        boolean latest = !content.versions().isEmpty() && content.versions().get(0) == v;
        return v.label() + " · " + v.channel()
                + (latest ? " · 最新" : "")
                + (isInstalled(v) ? " · 已安装" : "");
    }

    private Image cover(String url) {
        if (url == null || url.isBlank())
            return null;
        Image cached = covers.get(url);
        if (cached != null)
            return cached;
        try {
            String fetch = url;
            if (url.toLowerCase().endsWith(".webp")) {
                // JavaFX 21 不能解码 WebP，转成 PNG 再加载。
                fetch = "https://wsrv.nl/?url=" + java.net.URLEncoder.encode(
                        url, java.nio.charset.StandardCharsets.UTF_8)
                        + "&output=png&w=76&h=76";
            }
            Image image = new Image(fetch, 76, 76, true, true, true);
            covers.put(url, image);
            return image;
        } catch (Exception e) {
            return null;
        }
    }

    private void animateDetail() {
        if (detailCard == null)
            return;
        detailCard.setOpacity(0.35);
        detailCard.setTranslateY(8);
        FadeTransition fade = new FadeTransition(Duration.millis(130), detailCard);
        fade.setFromValue(0.35);
        fade.setToValue(1);
        TranslateTransition slide = new TranslateTransition(Duration.millis(150), detailCard);
        slide.setFromY(8);
        slide.setToY(0);
        fade.play();
        slide.play();
    }

    private final class Cell extends ListCell<Project> {
        private final Label name = new Label();
        private final Label by = new Label();
        private final Label text = new Label();
        private final VBox body = new VBox(2, name, by, text);
        private final StackPane icon = new StackPane();
        private final ImageView cover = new ImageView();
        private final Label fallback = new Label();
        private final Button add = new Button();
        private final Label addGlyph = new Label("+");
        private final StackPane graphic = new StackPane();

        Cell() {
            name.getStyleClass().add("version-id");
            by.getStyleClass().add("version-meta");
            text.getStyleClass().add("hint");
            text.setMaxWidth(300);
            body.setMinWidth(0);
            HBox.setHgrow(body, Priority.ALWAYS);
            icon.setMinSize(38, 38);
            icon.setPrefSize(38, 38);
            icon.getStyleClass().add("content-icon");
            cover.setFitWidth(38);
            cover.setFitHeight(38);
            cover.setPreserveRatio(true);
            cover.setSmooth(true);
            cover.setVisible(false);
            fallback.getStyleClass().add("content-initial");
            icon.getChildren().addAll(cover, fallback);
            add.getStyleClass().add("icon-btn");
            add.setStyle("-fx-background-color: transparent; -fx-padding: 0;");
            addGlyph.setStyle("-fx-text-fill: #2F6BFF; -fx-font-size: 18px; -fx-font-weight: bold;");
            addGlyph.setMouseTransparent(true);
            add.setGraphic(addGlyph);
            add.setMinSize(28, 28);
            add.setPrefSize(28, 28);
            add.setMaxSize(28, 28);
            add.setTooltip(new javafx.scene.control.Tooltip("加入待下载"));
            add.setOnAction(e -> {
                Project p = getItem();
                if (p != null)
                    togglePending(p);
            });
            HBox root = new HBox(10, icon, body, add);
            body.setMinWidth(0);
            body.setPrefWidth(300);
            body.setMaxWidth(300);
            root.setAlignment(Pos.CENTER_LEFT);
            root.getStyleClass().add("version-row");
            graphic.setAlignment(Pos.CENTER_LEFT);
            graphic.getChildren().setAll(root);
            graphic.setMaxWidth(Double.MAX_VALUE);
            setPadding(Insets.EMPTY);
            setGraphic(graphic);
        }

        @Override
        protected void updateItem(Project p, boolean empty) {
            super.updateItem(p, empty);
            if (empty || p == null) {
                setGraphic(null);
                return;
            }
            name.setText(p.title());
            by.setText((p.author() == null ? "" : p.author()) + " · "
                    + (p.downloads() > 0 ? "下载 " + p.downloads() : ""));
            text.setText(p.description() == null ? "" : Ui.ellipsis(p.description(), 110));
            Image image = ModsPage.this.cover(p.iconUrl());
            if (image != null && !image.isError()) {
                cover.setImage(image);
                cover.setVisible(true);
                fallback.setVisible(false);
            } else {
                cover.setImage(null);
                cover.setVisible(false);
                fallback.setVisible(true);
                fallback.setText(p.title() == null || p.title().isBlank()
                        ? "M" : p.title().substring(0, 1).toUpperCase());
            }
            boolean queued = pendingContains(p);
            addGlyph.setText(queued ? "✓" : "+");
            add.setTooltip(new javafx.scene.control.Tooltip(queued ? "移出待下载" : "加入待下载"));
            setGraphic(graphic);
        }
    }

    private final class PendingCell extends ListCell<PendingMod> {
        private final Label name = new Label();
        private final Label meta = new Label();
        private final StackPane icon = new StackPane();
        private final ImageView cover = new ImageView();
        private final Label fallback = new Label();
        private final Button remove = new Button("×");

        PendingCell() {
            name.getStyleClass().add("version-id");
            meta.getStyleClass().add("version-meta");
            icon.setMinSize(26, 26);
            icon.setPrefSize(26, 26);
            icon.setMaxSize(26, 26);
            icon.getStyleClass().add("content-icon");
            cover.setFitWidth(26);
            cover.setFitHeight(26);
            cover.setPreserveRatio(true);
            cover.setSmooth(true);
            fallback.getStyleClass().add("content-initial");
            icon.getChildren().addAll(cover, fallback);
            remove.getStyleClass().add("icon-btn");
            remove.setMinSize(22, 22);
            remove.setPrefSize(22, 22);
            remove.setStyle("-fx-padding: 0; -fx-font-size: 14px;");
            remove.setTooltip(new javafx.scene.control.Tooltip("移出待下载"));
            VBox text = new VBox(0, name, meta);
            text.setMinWidth(0);
            HBox row = new HBox(7, icon, text, Ui.grow(), remove);
            row.setAlignment(Pos.CENTER_LEFT);
            setGraphic(row);
            setPadding(new Insets(1, 4, 1, 4));
        }

        @Override
        protected void updateItem(PendingMod item, boolean empty) {
            super.updateItem(item, empty);
            if (empty || item == null) {
                setGraphic(null);
                return;
            }
            name.setText(item.project().title());
            meta.setText(item.version().fileName());
            Image image = ModsPage.this.cover(item.project().iconUrl());
            if (image != null && !image.isError()) {
                cover.setImage(image);
                cover.setVisible(true);
                fallback.setVisible(false);
            } else {
                cover.setImage(null);
                cover.setVisible(false);
                fallback.setVisible(true);
                String t = item.project().title();
                fallback.setText(t == null || t.isBlank() ? "M" : t.substring(0, 1).toUpperCase());
            }
            remove.setOnAction(e -> pending.remove(item));
        }
    }
}
