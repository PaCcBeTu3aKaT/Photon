package ru.astronika.photon.ui.conversation;
import javafx.geometry.*;
import javafx.scene.Node;
import javafx.scene.control.TextArea;
import javafx.scene.layout.*;

/** Keeps the text editor stable while ordinary messages are appended. */
public final class ComposerView extends HBox {
    public ComposerView(Node emoji,TextArea editor,Node attachment){
        super(5,emoji,editor,attachment);
        getStyleClass().add("compose");setAlignment(Pos.BOTTOM_CENTER);
        editor.setWrapText(true);editor.setMinWidth(40);editor.setMaxHeight(148);
        editor.setPrefRowCount(1);editor.setPrefColumnCount(12);
        HBox.setHgrow(editor,Priority.ALWAYS);
        editor.textProperty().addListener((o,old,text)->resize(editor));
        editor.widthProperty().addListener((o,old,width)->resize(editor));
        VBox.setMargin(this,new Insets(4,12,10,12));resize(editor);
    }
    private static void resize(TextArea editor){
        int columns=Math.max(15,(int)((editor.getWidth()-18)/Math.max(7,editor.getFont().getSize()*.53)));
        int lines=0;
        for(String part:editor.getText().split("\n",-1))lines+=Math.max(1,(part.length()+columns-1)/columns);
        int count=Math.max(1,Math.min(5,lines));
        if(editor.getPrefRowCount()!=count)editor.setPrefRowCount(count);
    }
}
