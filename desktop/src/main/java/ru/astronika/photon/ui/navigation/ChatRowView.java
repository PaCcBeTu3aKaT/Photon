package ru.astronika.photon.ui.navigation;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.OverrunStyle;
import javafx.scene.layout.*;

public final class ChatRowView extends HBox {
    private static Label label(String text,String style){
        Label result=new Label(text);result.getStyleClass().add(style);return result;
    }
    public ChatRowView(Node avatar, NavigationData.ChatRow data, boolean active, boolean dense) {
        getStyleClass().addAll("line","chat-row");
        if(active)getStyleClass().add("active");
        if(dense)getStyleClass().add("dense");
        setAlignment(Pos.CENTER_LEFT);setSpacing(10);setMaxWidth(Double.MAX_VALUE);
        Label title=label(data.title(),"chat-name");title.setMinWidth(0);title.setMaxWidth(Double.MAX_VALUE);
        title.setTextOverrun(OverrunStyle.ELLIPSIS);HBox.setHgrow(title,Priority.ALWAYS);
        Label time=label(data.time(),"caption");time.setMinWidth(Region.USE_PREF_SIZE);
        HBox top=new HBox(6,title,time);top.setAlignment(Pos.CENTER_LEFT);
        Label preview=label(data.preview(),data.draft()?"draft":"caption");
        preview.setMinWidth(0);preview.setMaxWidth(Double.MAX_VALUE);preview.setTextOverrun(OverrunStyle.ELLIPSIS);HBox.setHgrow(preview,Priority.ALWAYS);
        HBox bottom=new HBox(5,preview);bottom.setAlignment(Pos.CENTER_LEFT);
        if(data.pinned())bottom.getChildren().add(label("◆","caption"));
        if(data.muted())bottom.getChildren().add(label("−","caption"));
        if(data.mention())bottom.getChildren().add(label("@","signal"));
        if(data.unread()>0){
            Label counter=label(data.unread()>99?"99+":Integer.toString(data.unread()),"unread-badge");
            if(data.muted())counter.getStyleClass().add("muted-badge");
            bottom.getChildren().add(counter);
        }
        VBox content=new VBox(3,top,bottom);content.setMinWidth(0);content.setMaxWidth(Double.MAX_VALUE);HBox.setHgrow(content,Priority.ALWAYS);
        getChildren().addAll(avatar,content);
        setAccessibleText(data.title()+", "+data.preview()+", непрочитанных: "+data.unread());
    }
}
