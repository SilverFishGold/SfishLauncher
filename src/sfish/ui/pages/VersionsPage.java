package sfish.ui.pages;

import java.awt.Desktop;
import java.nio.file.Files;
import java.util.function.Consumer;

import javafx.collections.ListChangeListener;
import javafx.collections.transformation.FilteredList;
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
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import sfish.core.LauncherService;
import sfish.install.LoaderType;
import sfish.ui.Icons;
import sfish.ui.Theme;
import sfish.ui.Ui;
import sfish.version.VersionManifest;

/** 版本库：搜索、筛选、版本详情与安装/启动操作。 */
public final class VersionsPage {

    private final LauncherService service;
    private final VBox view;
    private final FilteredList<VersionManifest.Entry> filtered;
    private final ListView<VersionManifest.Entry> list;
    private final TextField search;
    private final ToggleGroup filterGroup = new ToggleGroup();
    private final Label count;
    private final Label detailId;
    private final Label detailTypeBadge;
    private final Label detailJavaBadge;
    private final Label detailDate;
    private final Label detailStatus;
    private final Label detailType;
    private final Label detailHint;
    private final VBox detailProgress;
    private final ProgressBar detailBar;
    private final Label detailProgressLabel;
    private final Button actionBtn;
    private final Button openBtn;
    private final ComboBox<LoaderType> loaderBox = new ComboBox<>();
    private final Label instanceLabel = Ui.label("", "caption");
    private VBox loaderWrap;
    private String filter = "all";
    private boolean syncing;

    public VersionsPage(LauncherService service, Consumer<String> navigate) {
        this.service = service;

        Label title = Ui.title("版本库");
        Label sub = Ui.subtitle("浏览、安装并启动 Minecraft 版本 · 原版离线可玩");
        VBox heading = new VBox(3, title, sub);

        search = new TextField();
        search.setPromptText("搜索版本，如 1.21");
        search.getStyleClass().add("field");
        HBox searchBox = new HBox(8, Icons.icon("search", 16, Theme.MUTED), search);
        searchBox.getStyleClass().add("search-box");
        searchBox.setAlignment(Pos.CENTER_LEFT);
        searchBox.setPrefWidth(252);
        searchBox.setMaxWidth(252);
        searchBox.setPrefHeight(38);
        HBox.setHgrow(search, Priority.ALWAYS);
        search.textProperty().addListener((o, a, b) -> refreshPredicate());

        Button refresh = Ui.iconButton("refresh", "刷新版本清单", Theme.INK_2, "");
        refresh.setOnAction(e -> service.refreshCatalog());

        HBox header = new HBox(14, heading, instanceLabel, Ui.grow(), searchBox, refresh);
        header.setAlignment(Pos.CENTER_LEFT);

        // 筛选
        HBox segments = new HBox(2);
        segments.getStyleClass().add("seg-group");
        addFilter(segments, "全部", "all", true);
        addFilter(segments, "正式版", "release", false);
        addFilter(segments, "快照", "snapshot", false);
        addFilter(segments, "已安装", "installed", false);

        count = Ui.label("", "caption");
        HBox toolbar = new HBox(10, segments, Ui.grow(), count);
        toolbar.setAlignment(Pos.CENTER_LEFT);

        // 列表
        filtered = new FilteredList<>(service.catalog(), e -> true);
        filtered.addListener((ListChangeListener<VersionManifest.Entry>) c ->
                count.setText(filtered.size() + " 个版本"));
        count.setText("0 个版本");
        list = new ListView<>(filtered);
        list.getStyleClass().add("version-list");
        list.setFixedCellSize(72);
        list.setFocusTraversable(false);
        list.setPlaceholder(emptyState());
        list.setCellFactory(lv -> new VersionCell(lv));
        VBox.setVgrow(list, Priority.ALWAYS);

        list.getSelectionModel().selectedItemProperty().addListener((o, a, b) -> {
            if (!syncing && b != null) {
                service.select(b);
                updateDetail(b);
            }
        });
        list.setOnMouseClicked(e -> {
            if (e.getClickCount() == 2)
                act();
        });

        // 详情
        Label detailCaption = Ui.label("版本详情", "caption");
        detailId = Ui.label("—", "detail-title");
        detailId.setWrapText(true);
        detailId.setMaxWidth(270);
        detailTypeBadge = Ui.badge("—", "badge-muted");
        detailJavaBadge = Ui.badge("Java 自动", "badge-muted");
        HBox badges = new HBox(6, detailTypeBadge, detailJavaBadge);

        detailDate = Ui.label("—", "kv-value");
        detailStatus = Ui.label("—", "kv-value");
        detailType = Ui.label("—", "kv-value");

        VBox kv = new VBox(10,
                kvRow("发布时间", detailDate),
                kvRow("版本类型", detailType),
                kvRow("安装状态", detailStatus));

        detailHint = Ui.label("", "hint");
        detailHint.setWrapText(true);

        loaderBox.getItems().setAll(LoaderType.values());
        loaderBox.getStyleClass().add("combo");
        loaderBox.setMaxWidth(Double.MAX_VALUE);
        loaderBox.setConverter(new javafx.util.StringConverter<LoaderType>() {
            @Override
            public String toString(LoaderType t) {
                return t == null ? "" : t.label;
            }

            @Override
            public LoaderType fromString(String s) {
                return null;
            }
        });
        loaderBox.getSelectionModel().select(LoaderType.NONE);
        loaderBox.valueProperty().addListener((o, a, b) -> updateActionText());

        loaderWrap = new VBox(6,
                Ui.label("下载加载器", "card-title"),
                loaderBox,
                Ui.label("一次下载原版 + 加载器，自动创建新实例；Fabric / Quilt 取最新稳定版，Forge 取推荐版。", "hint"));

        detailBar = new ProgressBar(0);
        detailBar.setMaxWidth(Double.MAX_VALUE);
        detailProgressLabel = Ui.label("", "caption");
        detailProgress = new VBox(6, detailBar, detailProgressLabel);
        detailProgress.setVisible(false);
        detailProgress.setManaged(false);

        actionBtn = new Button("下载并安装");
        actionBtn.getStyleClass().add("btn-primary");
        actionBtn.setMaxWidth(Double.MAX_VALUE);
        actionBtn.setFocusTraversable(false);
        actionBtn.setOnAction(e -> act());

        openBtn = new Button("打开版本目录");
        openBtn.getStyleClass().add("btn-ghost");
        openBtn.setMaxWidth(Double.MAX_VALUE);
        openBtn.setFocusTraversable(false);
        openBtn.setOnAction(e -> openVersionDir());

        Region gap = new Region();
        VBox.setVgrow(gap, Priority.ALWAYS);

        VBox detail = new VBox(12, detailCaption, detailId, badges, new Region() {
            {
                getStyleClass().add("divider");
                setMinHeight(1);
                setPrefHeight(1);
            }
        }, kv, loaderWrap, gap, detailProgress, detailHint, actionBtn, openBtn);
        detail.getStyleClass().add("card");
        detail.setPadding(new Insets(20));
        detail.setPrefWidth(312);
        detail.setMinWidth(300);
        detail.setMaxWidth(320);

        HBox body = new HBox(16, list, detail);
        HBox.setHgrow(list, Priority.ALWAYS);
        VBox.setVgrow(body, Priority.ALWAYS);
        HBox.setHgrow(body, Priority.ALWAYS);

        view = new VBox(14, header, toolbar, body);
        view.setPadding(new Insets(24, 26, 18, 26));

        // 监听
        service.selectedProperty().addListener((o, a, b) -> {
            if (b != null) {
                syncing = true;
                list.getSelectionModel().select(b);
                int index = filtered.indexOf(b);
                if (index >= 0)
                    list.scrollTo(Math.max(0, index - 2));
                syncing = false;
                updateDetail(b);
            }
        });
        service.stateProperty().addListener((o, a, b) -> updateDetail(service.selectedProperty().get()));
        service.installingIdProperty().addListener((o, a, b) -> updateDetail(service.selectedProperty().get()));
        service.installed().addListener((ListChangeListener<String>) c -> {
            refreshPredicate();
            updateDetail(service.selectedProperty().get());
        });
        service.progressProperty().addListener((o, a, b) -> updateProgress());

        refreshPredicate();
        VersionManifest.Entry sel = service.selectedProperty().get();
        if (sel != null) {
            syncing = true;
            list.getSelectionModel().select(sel);
            int index = filtered.indexOf(sel);
            if (index >= 0)
                list.scrollTo(Math.max(0, index - 2));
            syncing = false;
        }
        updateDetail(sel);
        updateInstanceLabel();
        service.currentInstanceProperty().addListener((o, a, b) -> updateInstanceLabel());
    }

    public Node view() {
        return view;
    }

    public void onShow() {
        refreshPredicate();
        updateInstanceLabel();
        VersionManifest.Entry sel = service.selectedProperty().get();
        if (sel != null) {
            syncing = true;
            list.getSelectionModel().select(sel);
            int index = filtered.indexOf(sel);
            if (index >= 0)
                list.scrollTo(Math.max(0, index - 2));
            syncing = false;
        }
    }

    private void updateInstanceLabel() {
        var inst = service.currentInstance();
        instanceLabel.setText(inst == null ? "" : "安装到：" + inst.name());
        instanceLabel.setStyle("-fx-text-fill: #6C7C96; -fx-background-color: #F1F6FF;"
                + "-fx-background-radius: 20; -fx-padding: 4 10;");
    }

    private void addFilter(HBox box, String text, String key, boolean selected) {
        ToggleButton b = new ToggleButton(text);
        b.getStyleClass().add("seg");
        b.setUserData(key);
        b.setToggleGroup(filterGroup);
        b.setSelected(selected);
        b.setFocusTraversable(false);
        b.setOnAction(e -> {
            filter = key;
            if (!b.isSelected())
                b.setSelected(true);
            refreshPredicate();
        });
        box.getChildren().add(b);
    }

    private void refreshPredicate() {
        String q = search.getText() == null ? "" : search.getText().trim().toLowerCase();
        filtered.setPredicate(e -> {
            if (!q.isEmpty() && !e.id.toLowerCase().contains(q))
                return false;
            return switch (filter) {
                case "release" -> e.isRelease();
                case "snapshot" -> e.isSnapshot();
                case "installed" -> service.isInstalled(e.id);
                default -> true;
            };
        });
        if (service.selectedProperty().get() == null && !filtered.isEmpty())
            list.getSelectionModel().select(0);
    }

    private HBox kvRow(String key, Label value) {
        Label k = Ui.label(key, "kv-key");
        k.setMinWidth(62);
        HBox row = new HBox(8, k, value);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    private void updateDetail(VersionManifest.Entry e) {
        if (e == null) {
            detailId.setText("—");
            detailDate.setText("—");
            detailStatus.setText("—");
            detailType.setText("—");
            detailHint.setText("从左侧选择一个版本查看详情。");
            actionBtn.setText("选择一个版本");
            actionBtn.setDisable(true);
            openBtn.setVisible(false);
            openBtn.setManaged(false);
            detailProgress.setVisible(false);
            detailProgress.setManaged(false);
            return;
        }

        boolean installed = service.isInstalled(e.id);
        LauncherService.State state = service.state();
        String installing = service.installingIdProperty().get();

        detailId.setText(e.id);
        detailTypeBadge.setText(e.typeLabel());
        detailTypeBadge.getStyleClass().setAll("badge", e.isRelease() ? "badge-release"
                : e.isSnapshot() ? "badge-snapshot"
                : "modded".equals(e.type) ? "badge-installed" : "badge-old");
        detailDate.setText(e.date());
        detailType.setText(e.typeLabel());
        detailStatus.setText(installed ? "已安装" : "未安装");
        detailStatus.setStyle(installed ? "-fx-text-fill: #1FA971;" : "-fx-text-fill: #8B9AB0;");
        detailJavaBadge.setText(installed ? javaLabel(e.id)
                : "Java " + Runtime.version().feature());

        if (state == LauncherService.State.INSTALLING && e.id.equals(installing)) {
            actionBtn.setText("正在安装…");
            actionBtn.setDisable(true);
            detailProgress.setVisible(true);
            detailProgress.setManaged(true);
        } else if (state == LauncherService.State.RUNNING && e.id.equals(service.runningIdProperty().get())) {
            actionBtn.setText("结束游戏");
            actionBtn.setDisable(false);
            detailProgress.setVisible(false);
            detailProgress.setManaged(false);
        } else if (state == LauncherService.State.RUNNING) {
            actionBtn.setText("游戏运行中");
            actionBtn.setDisable(true);
            detailProgress.setVisible(false);
            detailProgress.setManaged(false);
        } else if (state == LauncherService.State.STARTING || state == LauncherService.State.INSTALLING
                || state == LauncherService.State.LOADING) {
            actionBtn.setText("请稍候…");
            actionBtn.setDisable(true);
            detailProgress.setVisible(false);
            detailProgress.setManaged(false);
        } else if (installed) {
            actionBtn.setText("启动游戏");
            actionBtn.setDisable(false);
            detailProgress.setVisible(false);
            detailProgress.setManaged(false);
        } else {
            actionBtn.setText("下载并安装");
            actionBtn.setDisable(false);
            detailProgress.setVisible(false);
            detailProgress.setManaged(false);
        }

        boolean modded = "modded".equals(e.type);
        boolean showLoader = !modded;
        loaderWrap.setVisible(showLoader);
        loaderWrap.setManaged(showLoader);
        updateActionText();

        detailHint.setText(installed
                ? (showLoader
                        ? "选择加载器并下载，会创建新实例「版本号 + 加载器」，不修改当前实例。"
                        : "已安装到本地，可直接启动。首次启动会自动解压原生库。")
                : "一次下载原版与所选加载器，自动创建新实例；通常 300–800 MB。");
        openBtn.setVisible(installed);
        openBtn.setManaged(installed);
        updateProgress();
    }

    private String javaLabel(String id) {
        try {
            return "Java " + service.installer().readInstalled(id).javaMajor + "+";
        } catch (Exception e) {
            return "Java 自动";
        }
    }

    private void updateProgress() {
        double p = service.progressProperty().get();
        detailBar.setProgress(p < 0 ? ProgressBar.INDETERMINATE_PROGRESS : p);
        String detail = service.progressDetailProperty().get();
        String speed = service.speedProperty().get();
        detailProgressLabel.setText(speed == null || speed.isBlank() ? detail : detail + " · " + speed);
    }

    private void updateActionText() {
        VersionManifest.Entry e = service.selectedProperty().get();
        if (e == null || service.state() != LauncherService.State.IDLE)
            return;
        LoaderType lt = loaderBox.getValue() == null ? LoaderType.NONE : loaderBox.getValue();
        if ("modded".equals(e.type)) {
            actionBtn.setText("启动游戏");
            return;
        }
        boolean installed = service.isInstalled(e.id);
        if (installed && lt == LoaderType.NONE)
            actionBtn.setText("启动游戏");
        else if (installed)
            actionBtn.setText("下载 " + lt.label + " 实例");
        else
            actionBtn.setText(lt == LoaderType.NONE ? "下载并安装" : "安装原版 + " + lt.label);
    }

    private void act() {
        VersionManifest.Entry e = service.selectedProperty().get();
        if (e == null)
            return;
        if (service.state() == LauncherService.State.RUNNING
                && e.id.equals(service.runningIdProperty().get())) {
            service.stopGame();
            return;
        }
        if (service.state() != LauncherService.State.IDLE)
            return;
        LoaderType lt = loaderBox.getValue() == null ? LoaderType.NONE : loaderBox.getValue();
        if ("modded".equals(e.type) || (service.isInstalled(e.id) && lt == LoaderType.NONE))
            service.launch(e.id);
        else
            service.downloadGame(e, lt);
    }

    private void openVersionDir() {
        VersionManifest.Entry e = service.selectedProperty().get();
        if (e == null)
            return;
        try {
            java.nio.file.Path dir = service.installer().versionDir(e.id);
            if (Files.isDirectory(dir) && Desktop.isDesktopSupported())
                Desktop.getDesktop().open(dir.toFile());
        } catch (Exception ignored) {
        }
    }

    private Node emptyState() {
        VBox box = new VBox(10,
                Ui.iconBubble("search", Theme.BRAND, "#EAF2FF", 46),
                Ui.label("没有找到匹配的版本", "empty-title"),
                Ui.label("试试其他关键词，或切换筛选条件", "empty-sub"));
        box.setAlignment(Pos.CENTER);
        return box;
    }

    /** 虚拟化版本行。 */
    private final class VersionCell extends ListCell<VersionManifest.Entry> {
        private final HBox root = new HBox(12);
        private final Label id = new Label();
        private final Label type = new Label();
        private final Label meta = new Label();
        private final Label installed = Ui.badge("已安装", "badge-installed");
        private final HBox titleRow = new HBox(8, id, type, installed);
        private final VBox text = new VBox(3, titleRow, meta);
        private final StackPane chevron = new StackPane(Icons.icon("chevron", 15, Theme.MUTED));

        VersionCell(ListView<VersionManifest.Entry> lv) {
            id.getStyleClass().add("version-id");
            meta.getStyleClass().add("version-meta");
            titleRow.setAlignment(Pos.CENTER_LEFT);
            root.setAlignment(Pos.CENTER_LEFT);
            root.getStyleClass().add("version-row");
            root.getChildren().addAll(text, Ui.grow(), installed, chevron);
            root.prefWidthProperty().bind(lv.widthProperty().subtract(34));
            setGraphic(root);
            setPadding(Insets.EMPTY);
        }

        @Override
        protected void updateItem(VersionManifest.Entry e, boolean empty) {
            super.updateItem(e, empty);
            if (empty || e == null) {
                setGraphic(null);
                return;
            }
            id.setText(e.id);
            type.setText(e.typeLabel());
            type.getStyleClass().setAll("badge", e.isRelease() ? "badge-release"
                    : e.isSnapshot() ? "badge-snapshot"
                    : "modded".equals(e.type) ? "badge-installed" : "badge-old");
            meta.setText(e.date() + " · " + (service.isInstalled(e.id) ? "本地已安装" : "未安装"));
            installed.setVisible(service.isInstalled(e.id));
            installed.setManaged(service.isInstalled(e.id));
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
