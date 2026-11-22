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
    private final ListView<PendingMod> pendingList = new ListView<>();
    private final Label pendingTitle = Ui.label("待下载 0", "card-title");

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

        VBox left = new VBox(9, row, filters, list,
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
            Image image = new Image(url, 76, 76, true, true, true);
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

        Cell() {
            name.getStyleClass().add("version-id");
            by.getStyleClass().add("version-meta");
            text.getStyleClass().add("hint");
            text.setMaxWidth(430);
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
            HBox root = new HBox(10, icon, body);
            root.setAlignment(Pos.CENTER_LEFT);
            root.getStyleClass().add("version-row");
            setPadding(Insets.EMPTY);
            setGraphic(root);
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
            setGraphic(icon.getParent());
        }
    }
}
