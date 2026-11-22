module sfish {
    requires javafx.controls;
    requires javafx.fxml;
    requires java.desktop;
    requires java.net.http;

    exports sfish;
    opens sfish to javafx.graphics;
}
