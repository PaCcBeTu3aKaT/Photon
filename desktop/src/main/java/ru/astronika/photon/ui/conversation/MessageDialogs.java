package ru.astronika.photon.ui.conversation;

import javafx.geometry.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import ru.astronika.photon.*;
import java.util.*;
import java.util.function.Consumer;

/** Recipient selection is one searchable multi-select window; it preserves selections
 * when the query or group changes. */
public final class MessageDialogs {
    private MessageDialogs(){}
    public record ForwardRequest(List<String> recipients,String comment,boolean hideAuthor){}
    public static Optional<ForwardRequest> forward(Workspace w,List<String> ids,Consumer<Dialog<?>> style){
        Dialog<ForwardRequest> dialog=new Dialog<>();style.accept(dialog);dialog.setTitle("Переслать");
        ButtonType send=new ButtonType("Переслать",ButtonBar.ButtonData.OK_DONE);
        dialog.getDialogPane().getButtonTypes().addAll(send,ButtonType.CANCEL);
        TextField search=new TextField();search.setPromptText("Найти переписку");
        List<String> groups=new ArrayList<>(w.list("tabs"));groups.add(0,"");
        ComboBox<String> tab=new ComboBox<>();groups.forEach(id->tab.getItems().add(id.isEmpty()?"Все":w.title(id)));tab.getSelectionModel().selectFirst();
        LinkedHashSet<String> selected=new LinkedHashSet<>();
        ListView<String> list=new ListView<>();list.setPrefSize(415,240);
        Label count=new Label("Выберите получателей");
        Runnable update=()->{count.setText(selected.isEmpty()?"Выберите получателей":"Получателей: "+selected.size());dialog.getDialogPane().lookupButton(send).setDisable(selected.isEmpty());};
        list.setCellFactory(view->new ListCell<>(){
            @Override public void updateItem(String id,boolean empty){
                super.updateItem(id,empty);setGraphic(null);setText(null);
                if(empty||id==null)return;
                String name=w.d.path(id);CheckBox tick=new CheckBox(name);tick.setSelected(selected.contains(id));
                tick.getStyleClass().add("forward-row");tick.setMaxWidth(Double.MAX_VALUE);tick.setOnAction(e->{if(tick.isSelected())selected.add(id);else selected.remove(id);update.run();});setGraphic(tick);
                setOnMouseClicked(e->{if(!(e.getTarget() instanceof CheckBox)&&!isEmpty()&&e.getButton()==javafx.scene.input.MouseButton.PRIMARY&&e.getTarget()==this)tick.fire();});
            }
        });
        Runnable refresh=()->{
            String query=search.getText().strip().toLowerCase(Locale.ROOT),group=groups.get(Math.max(0,tab.getSelectionModel().getSelectedIndex()));
            LinkedHashSet<String> order=new LinkedHashSet<>();if(group.isEmpty()){order.add("saved");order.addAll(w.list("recent"));}
            order.addAll(w.chats(group,false,""));order.addAll(w.chats(group,true,""));
            list.getItems().setAll(order.stream().filter(id->(id.equals("saved")&&group.isEmpty()||w.list("chats").contains(id)&&w.d.matches(group,id))&&w.d.writable(id))
                .filter(id->(w.d.path(id)+" "+w.get("handle."+id)).toLowerCase(Locale.ROOT).contains(query)).toList());
        };
        search.textProperty().addListener((o,a,b)->refresh.run());tab.setOnAction(e->refresh.run());refresh.run();
        Label preview=new Label(ids.size()+" сообщ. · "+Discussions.excerpt(Markup.preview(w,w.title(ids.get(0)))));
        preview.getStyleClass().add("forward-preview");preview.setMaxWidth(415);preview.setWrapText(true);
        TextField comment=new TextField();comment.setPromptText("Комментарий (необязательно)");
        CheckBox hide=new CheckBox("Скрыть имя отправителя");
        HBox filters=new HBox(8,search,tab);HBox.setHgrow(search,Priority.ALWAYS);
        VBox box=new VBox(9,filters,list,count,preview,comment,hide);box.setPadding(new Insets(8));dialog.getDialogPane().setContent(box);
        update.run();dialog.setResultConverter(b->b==send?new ForwardRequest(List.copyOf(selected),comment.getText(),hide.isSelected()):null);
        return dialog.showAndWait();
    }
    public static Optional<Boolean> delete(Workspace w,List<String> ids,Consumer<Dialog<?>> style){
        Dialog<Boolean> dialog=new Dialog<>();style.accept(dialog);dialog.setTitle(ids.size()==1?"Удалить сообщение?":"Удалить сообщения?");
        ButtonType remove=new ButtonType("Удалить",ButtonBar.ButtonData.OK_DONE);dialog.getDialogPane().getButtonTypes().addAll(remove,ButtonType.CANCEL);
        CheckBox all=new CheckBox("Удалить у всех участников");boolean permitted=ids.stream().allMatch(w::canDeleteEverywhere);all.setDisable(!permitted);
        Label note=new Label("Удаление у всех доступно для собственных сообщений. В локальных чатах удаление действует на этом устройстве.");note.setWrapText(true);note.setMaxWidth(370);note.getStyleClass().add("caption");
        VBox box=new VBox(10,new Label("Удалённые сообщения нельзя восстановить."),all,note);box.setPadding(new Insets(8));dialog.getDialogPane().setContent(box);
        dialog.getDialogPane().lookupButton(remove).getStyleClass().add("danger");
        dialog.setResultConverter(b->b==remove?all.isSelected():null);return dialog.showAndWait();
    }
}
