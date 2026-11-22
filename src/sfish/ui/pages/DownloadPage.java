package sfish.ui.pages;

import java.util.ArrayList;
import java.util.List;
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
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import sfish.core.LauncherService;
import sfish.install.LoaderType;
import sfish.ui.Theme;
import sfish.ui.Ui;
import sfish.version.VersionManifest;

/** HMCL 式游戏下载：选版本 + 加载器，一次创建实例并安装。 */
public final class DownloadPage {

    private final LauncherService service;
    private final Consumer<String> toast;
    private final Consumer<String> navigate;
    private final StackPane view;
    private final ListView<VersionManifest.Entry> list = new ListView<>();
    private final TextField searchField = new TextField();
    private final ComboBox<String> channel = new ComboBox<>();
    private final ToggleGroup loaderGroup = new ToggleGroup();
    private final Label selectedId = Ui.label("选择一个版本", "detail-title");
    private final Label selectedMeta = Ui.label("", "version-meta");
    private final Label preview = Ui.label("", "hint");
    private final Label status = Ui.label("", "caption");
    private final Button install = new Button("开始下载");
    private final ProgressBar progress = new ProgressBar(0);
    private boolean wasInstalling;

    public DownloadPage(LauncherService service, Consumer<String> toast, Consumer<String> navigate) {
        this.service = service;
        this.toast = toast;
        this.navigate = navigate;

        Label title = Ui.title("下载游戏");
        Label sub = Ui.subtitle("选择版本和加载器，一次创建独立实例；不再先装原版再补加载器");
        HBox header = new HBox(12, new VBox(3, title, sub), Ui.grow());
        header.setAlignment(Pos.CENTER_LEFT);

        searchField.getStyleClass().add("field");
        searchField.setPromptText("搜索版本，例如 1.20.1 / 26.3");
        searchField.textProperty().addListener((o, a, b) -> rebuild());
        channel.getItems().addAll("正式版", "全部版本");
        channel.getSelectionModel().selectFirst();
        channel.getStyleClass().add("combo");
        channel.setPrefWidth(118);
        channel.valueProperty().addListener((o, a, b) -> rebuild());

        list.getStyleClass().add("version-list");
        list.setCellFactory(lv -> new Cell());
        list.setMinWidth(0);
        list.setPrefWidth(0);
        list.setMaxWidth(Double.MAX_VALUE);
        VBox.setVgrow(list, Priority.ALWAYS);

        VBox left = new VBox(10,
                new HBox(8, searchField, channel),
                list);
        left.getStyleClass().add("card");
        left.setPadding(new Insets(16));
        left.setMinWidth(0);
        left.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(left, Priority.ALWAYS);

        ToggleButton none = loaderButton("原版", LoaderType.NONE);
        ToggleButton fabric = loaderButton("Fabric", LoaderType.FABRIC);
        ToggleButton quilt = loaderButton("Quilt", LoaderType.QUILT);
        ToggleButton forge = loaderButton("Forge", LoaderType.FORGE);
        ToggleButton neo = loaderButton("NeoForge", LoaderType.NEOFORGE);
        none.setSelected(true);
        HBox loaders = new HBox(6);
        loaders.getChildren().addAll(none, fabric, quilt);
        HBox loaders2 = new HBox(6);
        loaders2.getChildren().addAll(forge, neo);
        VBox loaderRows = new VBox(6, loaders, loaders2);

        install.getStyleClass().add("btn-primary");
        install.setMaxWidth(Double.MAX_VALUE);
        install.setOnAction(e -> start());
        progress.setMaxWidth(Double.MAX_VALUE);
        progress.setProgress(0);

        VBox detail = new VBox(12,
                Ui.label("安装新实例", "section-title"),
                selectedId,
                selectedMeta,
                new HBox(8, Ui.label("加载器", "card-title")),
                loaderRows,
                preview,
                status,
                progress,
                install);
        detail.getStyleClass().add("card");
        detail.setPadding(new Insets(20));
        detail.setPrefWidth(330);
        detail.setMinWidth(310);
        detail.setMaxWidth(330);
        HBox.setHgrow(detail, Priority.NEVER);
        selectedId.setWrapText(true);

        HBox body = new HBox(16, left, detail);
        HBox.setHgrow(left, Priority.ALWAYS);
        VBox content = new VBox(16, header, body);
        content.setPadding(new Insets(24, 26, 20, 26));
        view = new StackPane(content);

        service.manifestProperty().addListener((o, a, b) -> rebuild());
        service.stateProperty().addListener((o, a, b) -> updateState());
        service.progressProperty().addListener((o, a, b) ->
                progress.setProgress(b.doubleValue() < 0 ? ProgressBar.INDETERMINATE_PROGRESS
                        : b.doubleValue()));
        service.progressDetailProperty().addListener((o, a, b) -> status.setText(b == null ? "" : b));
        list.getSelectionModel().selectedItemProperty().addListener((o, a, b) -> updateSelected(b));
        rebuild();
    }

    public Node view() {
        return view;
    }

    public void onShow() {
        rebuild();
    }

    private ToggleButton loaderButton(String text, LoaderType type) {
        ToggleButton b = new ToggleButton(text);
        b.getStyleClass().add("loader-tab");
        b.setUserData(type);
        b.setToggleGroup(loaderGroup);
        b.setMaxWidth(Double.MAX_VALUE);
        b.setOnAction(e -> updateSelected(list.getSelectionModel().getSelectedItem()));
        return b;
    }

    private LoaderType loader() {
        var t = loaderGroup.getSelectedToggle();
        return t == null ? LoaderType.NONE : (LoaderType) t.getUserData();
    }

    private void rebuild() {
        if (service.manifest() == null)
            return;
        String q = searchField.getText() == null ? "" : searchField.getText().trim().toLowerCase();
        boolean showSnapshots = "全部版本".equals(channel.getValue());
        List<VersionManifest.Entry> items = new ArrayList<>();
        for (VersionManifest.Entry e : service.catalog()) {
            if ("modded".equals(e.type))
                continue;
            if (!showSnapshots && !e.isRelease())
                continue;
            if (!q.isEmpty() && !e.id.toLowerCase().contains(q))
                continue;
            items.add(e);
        }
        VersionManifest.Entry old = list.getSelectionModel().getSelectedItem();
        list.getItems().setAll(items);
        if (old != null && items.contains(old))
            list.getSelectionModel().select(old);
        else if (!items.isEmpty())
            list.getSelectionModel().select(0);
        else
            updateSelected(null);
    }

    private void updateSelected(VersionManifest.Entry e) {
        if (e == null) {
            selectedId.setText("没有匹配的版本");
            selectedMeta.setText("");
            preview.setText("");
            install.setDisable(true);
            return;
        }
        LoaderType lt = loader();
        selectedId.setText(e.id);
        selectedMeta.setText(e.typeLabel() + " · " + e.date());
        preview.setText("将创建实例：" + e.id + " "
                + (lt == LoaderType.NONE ? "原版" : lt.label));
        install.setDisable(service.state() != LauncherService.State.IDLE);
        install.setText("下载 " + (lt == LoaderType.NONE ? "原版" : lt.label));
    }

    private void start() {
        VersionManifest.Entry e = list.getSelectionModel().getSelectedItem();
        if (e == null || service.state() != LauncherService.State.IDLE)
            return;
        wasInstalling = true;
        service.downloadGame(e, loader());
        install.setDisable(true);
        install.setText("正在下载…");
        status.setText("正在准备 " + e.id);
        toast.accept("已开始下载：" + e.id + " " + loader().label);
    }

    private void updateState() {
        boolean idle = service.state() == LauncherService.State.IDLE;
        install.setDisable(!idle || list.getSelectionModel().getSelectedItem() == null);
        if (service.state() == LauncherService.State.INSTALLING) {
            install.setText("正在下载…");
        } else if (idle && wasInstalling) {
            wasInstalling = false;
            install.setText("再下载一个");
            toast.accept("下载完成，已创建实例");
            navigate.accept("instances");
        } else if (idle) {
            updateSelected(list.getSelectionModel().getSelectedItem());
        } else {
            install.setText("请稍候…");
        }
    }

    private final class Cell extends ListCell<VersionManifest.Entry> {
        private final Label id = new Label();
        private final Label meta = new Label();
        private final Label badge = new Label();
        private final HBox root = new HBox(10, new VBox(2, new HBox(8, id, badge), meta));

        Cell() {
            id.getStyleClass().add("version-id");
            meta.getStyleClass().add("version-meta");
            root.setAlignment(Pos.CENTER_LEFT);
            root.getStyleClass().add("version-row");
            setPadding(Insets.EMPTY);
            setGraphic(root);
        }

        @Override
        protected void updateItem(VersionManifest.Entry e, boolean empty) {
            super.updateItem(e, empty);
            if (empty || e == null) {
                setGraphic(null);
                return;
            }
            id.setText(e.id);
            meta.setText(e.date() + (service.isInstalled(e.id) ? " · 已安装" : " · 未安装"));
            badge.setText(e.typeLabel());
            badge.getStyleClass().setAll("badge", e.isRelease() ? "badge-release" : "badge-snapshot");
            setGraphic(root);
        }
    }
}
