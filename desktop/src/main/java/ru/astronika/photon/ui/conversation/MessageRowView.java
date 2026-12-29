package ru.astronika.photon.ui.conversation;
import javafx.geometry.*;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.layout.*;

/** Shared date and unread separators remain centered, independently of bubble alignment. */
public final class MessageRowView extends VBox {
    public MessageRowView(Node content, MessagePresentation.Row row, boolean unread) {
        getStyleClass().add("message-row");
        setSpacing(4);setPadding(new Insets(row.groupStart()?6:1,12,2,12));
        if(row.newDay()&&!row.date().isEmpty())separator(row.date(),"date-divider");
        if(unread)separator("Непрочитанные сообщения","unread-divider");
        HBox line=new HBox(content);
        line.setAlignment(row.own()&&!row.flat()?Pos.CENTER_RIGHT:Pos.CENTER_LEFT);
        if(row.flat() && content instanceof Region region){HBox.setHgrow(region,Priority.ALWAYS);}
        getChildren().add(line);
    }
    private void separator(String text,String style){
        Label label=new Label(text);label.getStyleClass().add(style);
        HBox line=new HBox(label);line.setAlignment(Pos.CENTER);getChildren().add(line);
    }
}
