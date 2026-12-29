package ru.astronika.photon.ui.navigation;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import java.util.List;
import java.util.function.Function;

/** JavaFX VirtualFlow owns recycling. No node is allocated for an off-screen row. */
public final class NavigationList extends ListView<NavigationData.Entry> {
    public NavigationList(Function<NavigationData.Entry, Node> renderer) {
        getStyleClass().add("navigation-list");
        setFocusTraversable(false);
        setCellFactory(list -> new ListCell<>() {
            { setMinWidth(0); prefWidthProperty().bind(list.widthProperty().subtract(12)); }
            @Override protected void updateItem(NavigationData.Entry entry, boolean empty) {
                super.updateItem(entry,empty);
                setText(null);setGraphic(null);
                if (empty || entry==null) return;
                Node node=renderer.apply(entry);
                if(node instanceof Region r){r.setMinWidth(0);r.prefWidthProperty().bind(widthProperty().subtract(2));r.setMaxWidth(Double.MAX_VALUE);}
                setGraphic(node);
            }
        });
        VBox.setVgrow(this,Priority.ALWAYS);
    }
    public void replace(List<NavigationData.Entry> entries){
        if(!getItems().equals(entries)) getItems().setAll(entries);
        else refresh();
    }
}
