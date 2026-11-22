package sfish.ui.pages;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

import javafx.collections.ListChangeListener;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;
import sfish.content.ContentService;
import sfish.content.ContentSource;
import sfish.content.ContentType;
import sfish.content.Project;
import sfish.content.ProjectVersion;
import sfish.core.LauncherService;
import sfish.ui.Icons;
import sfish.ui.Theme;
import sfish.ui.Ui;

/** 资源下载：Modrinth / CurseForge 的模组、整合包、资源包与光影。 */
public final class ContentPage {

    private static final Map<String, Image> ICONS = new HashMap<>();

    private final LauncherService launcher;
    private final ContentService content;
    private final Consumer<String> toast;
    private final Consumer<String> navigate;
    private final VBox view;
    private final ListView<Project> list;
    private final ComboBox<ProjectVersion> versionBox = new ComboBox<>();
    private final TextField searchField = new TextField();
    private final Label statusLabel;
    private final Label gameLabel;
    private final Label sourceHint;
    private final ProgressIndicator spinner = new ProgressIndicator();
    private final ProgressBar progress = new ProgressBar();
    private final Label progressLabel;
    private final Button downloadBtn;
    private final Label detailTitle = new Label("选择一个项目");
    private final Label detailAuthor = new Label("");
    private final Label detailDesc = new Label("");
    private final Label detailMeta = new Label("");
    private final StackPane detailIcon = new StackPane();
    private final Label destLabel = new Label("");

    private ContentType type = ContentType.MOD;
    private ContentSource source = ContentSource.MODRINTH;
    private String loader = "";

    public ContentPage(LauncherService launcher, ContentService content,
                       Consumer<String> toast, Consumer<String> navigate) {
        this.launcher = launcher;
        this.content = content;
        this.toast = toast;
        this.navigate = navigate;

        Label title = Ui.title("资源下载");
        Label sub = Ui.subtitle("Modrinth · CurseForge，模组 / 整合包 / 资源包 / 光影");
        gameLabel = Ui.label("", "caption");
        gameLabel.getStyleClass().add("soft-chip");
        sourceHint = Ui.label("", "hint");

        HBox header = new HBox(12, new VBox(3, title, sub), Ui.grow(), gameLabel);
        header.setAlignment(Pos.CENTER_LEFT);

        // 搜索行
        searchField.getStyleClass().add("field");
        searchField.setPromptText("搜索模组、整合包、资源包或光影");
        HBox searchBox = new HBox(8, Icons.icon("search", 16, Theme.MUTED), searchField);
        searchBox.getStyleClass().add("search-box");
        searchBox.setAlignment(Pos.CENTER_LEFT);
        searchBox.setPrefWidth(330);
        searchBox.setMaxWidth(330);
        HBox.setHgrow(searchField, Priority.ALWAYS);
        searchField.setOnAction(e -> search());

        Button searchBtn = Ui.button("搜索", "btn-primary", "search",
                javafx.scene.paint.Color.WHITE);
        searchBtn.setOnAction(e -> search());

        HBox row1 = new HBox(10, searchBox, searchBtn, Ui.grow(), sourceHint);
        row1.setAlignment(Pos.CENTER_LEFT);

        // 类型 / 来源 / loader
        HBox typeSeg = new HBox(2);
        typeSeg.getStyleClass().add("seg-group");
        ToggleGroup typeGroup = new ToggleGroup();
        for (ContentType t : ContentType.values()) {
            ToggleButton b = new ToggleButton(t.label);
            b.getStyleClass().add("seg");
            b.setToggleGroup(typeGroup);
            b.setSelected(t == type);
            b.setUserData(t);
            b.setFocusTraversable(false);
            b.setOnAction(e -> {
                if (!b.isSelected()) {
                    b.setSelected(true);
                    return;
                }
                type = (ContentType) b.getUserData();
                search();
            });
            typeSeg.getChildren().add(b);
        }

        HBox sourceSeg = new HBox(2);
        sourceSeg.getStyleClass().add("seg-group");
        ToggleGroup sourceGroup = new ToggleGroup();
        for (ContentSource s : ContentSource.values()) {
            ToggleButton b = new ToggleButton(s.label);
            b.getStyleClass().add("seg");
            b.setToggleGroup(sourceGroup);
            b.setSelected(s == source);
            b.setUserData(s);
            b.setFocusTraversable(false);
            b.setOnAction(e -> {
                if (!b.isSelected()) {
                    b.setSelected(true);
                    return;
                }
                source = (ContentSource) b.getUserData();
                content.setSource(source);
                updateSourceHint();
                search();
            });
            sourceSeg.getChildren().add(b);
        }

        ComboBox<String> loaderBox = new ComboBox<>();
        loaderBox.getItems().addAll("全部加载器", "Fabric", "Forge", "NeoForge", "Quilt");
        loaderBox.getSelectionModel().selectFirst();
        loaderBox.getStyleClass().add("combo");
        loaderBox.setPrefWidth(120);
        loaderBox.valueProperty().addListener((o, a, b) -> {
            loader = switch (b == null ? "" : b) {
                case "Fabric" -> "fabric";
                case "Forge" -> "forge";
                case "NeoForge" -> "neoforge";
                case "Quilt" -> "quilt";
                default -> "";
            };
            if (!content.results().isEmpty())
                search();
        });

        HBox row2 = new HBox(10, typeSeg, sourceSeg, loaderBox, Ui.grow(), statusLabel = new Label());
        statusLabel.getStyleClass().add("caption");
        row2.setAlignment(Pos.CENTER_LEFT);

        // 结果列表
        list = new ListView<>(content.results());
        list.getStyleClass().add("content-list");
        list.setFixedCellSize(82);
        list.setFocusTraversable(false);
        list.setPlaceholder(emptyState());
        list.setCellFactory(lv -> new ProjectCell());
        list.getSelectionModel().selectedItemProperty().addListener((o, a, b) -> {
            if (b != null && b != content.selectedProperty().get())
                content.select(b, loader);
        });
        VBox.setVgrow(list, Priority.ALWAYS);

        // 详情
        detailTitle.getStyleClass().add("card-title");
        detailTitle.setWrapText(true);
        detailAuthor.getStyleClass().add("hint");
        detailDesc.getStyleClass().add("hint");
        detailDesc.setWrapText(true);
        detailMeta.getStyleClass().add("hint");
        detailMeta.setWrapText(true);
        detailIcon.setMinSize(54, 54);
        detailIcon.setPrefSize(54, 54);
        detailIcon.setMaxSize(54, 54);
        detailIcon.getStyleClass().add("icon-bubble");
        detailIcon.setStyle("-fx-background-color: #EAF2FF; -fx-background-radius: 14;");

        HBox detailHead = new HBox(12, detailIcon, new VBox(2, detailTitle, detailAuthor));
        detailHead.setAlignment(Pos.CENTER_LEFT);

        versionBox.setMaxWidth(Double.MAX_VALUE);
        versionBox.getStyleClass().add("combo");
        versionBox.setConverter(new StringConverter<>() {
            @Override
            public String toString(ProjectVersion v) {
                return v == null ? "" : v.label();
            }

            @Override
            public ProjectVersion fromString(String s) {
                return null;
            }
        });
        versionBox.valueProperty().addListener((o, a, b) -> {
            content.selectedVersionProperty().set(b);
            updateDownloadState();
        });

        progress.setMaxWidth(Double.MAX_VALUE);
        progressLabel = Ui.label("", "hint");
        progressLabel.setWrapText(true);
        Ui.bindVisible(progress, content.downloadingProperty());
        Ui.bindVisible(progressLabel, content.downloadingProperty());
        destLabel.getStyleClass().add("hint");
        destLabel.setWrapText(true);

        downloadBtn = new Button("下载到 mods");
        downloadBtn.getStyleClass().add("btn-primary");
        downloadBtn.setMaxWidth(Double.MAX_VALUE);
        downloadBtn.setFocusTraversable(false);
        downloadBtn.setOnAction(e -> {
            Project p = content.selectedProperty().get();
            ProjectVersion v = versionBox.getValue();
            if (p != null && v != null)
                content.download(p, v, toast);
        });

        Region gap = new Region();
        VBox.setVgrow(gap, Priority.ALWAYS);
        VBox detail = new VBox(11, detailHead, detailDesc, detailMeta,
                new Region() {
                    {
                        getStyleClass().add("divider");
                        setMinHeight(1);
                        setPrefHeight(1);
                    }
                },
                Ui.label("选择文件版本", "card-title"),
                versionBox, destLabel, gap, progress, progressLabel, downloadBtn);
        detail.getStyleClass().add("card");
        detail.setPadding(new Insets(18));
        detail.setPrefWidth(334);
        detail.setMinWidth(320);
        detail.setMaxWidth(344);

        HBox body = new HBox(14, list, detail);
        HBox.setHgrow(list, Priority.ALWAYS);
        VBox.setVgrow(body, Priority.ALWAYS);

        view = new VBox(12, header, row1, row2, body);
        view.setPadding(new Insets(24, 26, 18, 26));

        // 监听
        content.versions().addListener((ListChangeListener<ProjectVersion>) c -> {
            versionBox.getItems().setAll(content.versions());
            if (!content.versions().isEmpty())
                versionBox.getSelectionModel().selectFirst();
            updateDetail();
        });
        content.selectedProperty().addListener((o, a, b) -> {
            if (b != null)
                list.getSelectionModel().select(b);
            updateDetail();
        });
        content.statusProperty().addListener((o, a, b) -> statusLabel.setText(b));
        content.loadingProperty().addListener((o, a, b) -> {
            spinner.setVisible(b);
            spinner.setManaged(b);
            updateDownloadState();
        });
        content.progressTextProperty().addListener((o, a, b) -> progressLabel.setText(b));
        content.progressProperty().addListener((o, a, b) -> {
            double v = b.doubleValue();
            progress.setProgress(v < 0 ? ProgressBar.INDETERMINATE_PROGRESS : v);
        });

        spinner.setPrefSize(16, 16);
        spinner.setMaxSize(16, 16);
        spinner.setVisible(false);
        spinner.setManaged(false);
        row2.getChildren().add(spinner);

        updateSourceHint();
        updateGameLabel();
        launcher.selectedProperty().addListener((o, a, b) -> updateGameLabel());
        updateDetail();
        updateDownloadState();
    }

    public Node view() {
        return view;
    }

    public void onShow() {
        updateGameLabel();
        updateSourceHint();
        if (content.results().isEmpty())
            search();
        versionBox.getItems().setAll(content.versions());
    }

    private void search() {
        content.search(type, searchField.getText(), loader);
        destLabel.setText("下载位置：" + launcher.gameDir() + "\\" + type.folder);
    }

    private void updateSourceHint() {
        boolean cf = source == ContentSource.CURSEFORGE;
        boolean hasKey = launcher.config().curseForgeKey != null
                && !launcher.config().curseForgeKey.isBlank();
        if (cf && !hasKey) {
            sourceHint.setText("CurseForge 需要 API Key");
            sourceHint.setStyle("-fx-text-fill: #C07A14;");
            sourceHint.setOnMouseClicked(e -> navigate.accept("settings"));
        } else if (cf) {
            sourceHint.setText("已配置 CurseForge Key");
            sourceHint.setStyle("-fx-text-fill: #1FA971;");
            sourceHint.setOnMouseClicked(null);
        } else {
            sourceHint.setText("Modrinth 无需 Key");
            sourceHint.setStyle("-fx-text-fill: #93A2B9;");
            sourceHint.setOnMouseClicked(null);
        }
    }

    private void updateGameLabel() {
        String gv = content.gameVersion();
        gameLabel.setText(gv.isBlank() ? "游戏版本：未选择" : "游戏版本：" + gv);
        destLabel.setText("下载位置：game\\" + type.folder);
    }

    private void updateDetail() {
        Project p = content.selectedProperty().get();
        if (p == null) {
            detailTitle.setText("选择一个项目");
            detailAuthor.setText("");
            detailDesc.setText("");
            detailMeta.setText("");
            detailIcon.getChildren().setAll(Icons.icon("box", 22, Theme.BRAND));
            versionBox.getItems().clear();
            destLabel.setText("");
            return;
        }
        detailTitle.setText(p.title());
        detailAuthor.setText("by " + (p.author() == null || p.author().isBlank() ? "未知作者" : p.author())
                + "  ·  " + formatDownloads(p.downloads()) + " 次下载");
        detailDesc.setText(p.description());
        detailMeta.setText(p.type().label + " · " + p.source().label);
        detailIcon.getChildren().setAll(iconNode(p.iconUrl(), 54));
        if (p.type() == ContentType.MODPACK) {
            destLabel.setText("下载位置：game\\modpacks\\"
                    + (p.slug() == null ? p.id() : p.slug())
                    + "\\（当前版本下载整合包文件，需手动导入）");
        } else {
            destLabel.setText("下载位置：game\\" + p.type().folder);
        }
        downloadBtn.setText("下载到 " + p.type().folder);
        updateDownloadState();
    }

    private void updateDownloadState() {
        boolean busy = content.loadingProperty().get();
        boolean hasSelection = content.selectedProperty().get() != null && versionBox.getValue() != null;
        downloadBtn.setDisable(busy || !hasSelection);
        if (content.selectedProperty().get() != null
                && content.selectedProperty().get().type() == ContentType.MODPACK) {
            downloadBtn.setText("下载整合包文件");
        } else if (content.selectedProperty().get() != null) {
            downloadBtn.setText("下载到 " + content.selectedProperty().get().type().folder);
        }
    }

    private Node emptyState() {
        VBox box = new VBox(10,
                Ui.iconBubble("search", Theme.BRAND, "#EAF2FF", 46),
                Ui.label("搜索 Modrinth / CurseForge 资源", "empty-title"),
                Ui.label("输入关键词，或直接点击搜索浏览热门项目", "empty-sub"));
        box.setAlignment(Pos.CENTER);
        return box;
    }

    private Node iconNode(String url, double size) {
        if (url == null || url.isBlank())
            return Icons.icon("box", size * 0.42, Theme.BRAND);
        Image image = ICONS.computeIfAbsent(url,
                u -> new Image(u, size, size, true, true, true));
        if (image.isError())
            return Icons.icon("box", size * 0.42, Theme.BRAND);
        ImageView view = new ImageView(image);
        view.setFitWidth(size);
        view.setFitHeight(size);
        view.setPreserveRatio(true);
        view.setSmooth(true);
        return view;
    }

    private static String formatDownloads(long n) {
        if (n >= 1_000_000)
            return String.format("%.1fM", n / 1_000_000.0);
        if (n >= 1_000)
            return String.format("%.1fK", n / 1_000.0);
        return String.valueOf(n);
    }

    private final class ProjectCell extends ListCell<Project> {
        private final HBox root = new HBox(12);
        private final StackPane icon = new StackPane();
        private final Label title = new Label();
        private final Label meta = new Label();
        private final Label desc = new Label();
        private final VBox text = new VBox(2);

        ProjectCell() {
            icon.setMinSize(44, 44);
            icon.setPrefSize(44, 44);
            icon.setMaxSize(44, 44);
            title.getStyleClass().add("version-id");
            meta.getStyleClass().add("version-meta");
            desc.getStyleClass().add("hint");
            desc.setMaxWidth(Double.MAX_VALUE);
            text.getChildren().addAll(title, meta, desc);
            HBox.setHgrow(text, Priority.ALWAYS);
            root.getChildren().addAll(icon, text);
            root.getStyleClass().add("content-row");
            root.setAlignment(Pos.CENTER_LEFT);
            root.prefWidthProperty().bind(widthProperty().subtract(16));
            setGraphic(root);
            setPadding(Insets.EMPTY);
        }

        @Override
        protected void updateItem(Project p, boolean empty) {
            super.updateItem(p, empty);
            if (empty || p == null) {
                setGraphic(null);
                return;
            }
            title.setText(p.title());
            meta.setText((p.author() == null || p.author().isBlank() ? "未知作者" : p.author())
                    + "  ·  " + formatDownloads(p.downloads()) + " 次下载  ·  " + p.type().label);
            desc.setText(p.description());
            icon.getChildren().setAll(iconNode(p.iconUrl(), 44));
            setGraphic(root);
            updateSelected(isSelected());
        }

        @Override
        public void updateSelected(boolean selected) {
            super.updateSelected(selected);
            root.getStyleClass().remove("selected");
            if (selected)
                root.getStyleClass().add("selected");
        }
    }
}
