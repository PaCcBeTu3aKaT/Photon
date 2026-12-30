package ru.astronika.photon;

import java.util.*;
import javafx.geometry.*;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.input.*;
import javafx.scene.layout.*;
import javafx.stage.Stage;

/** A second view on the same message IDs, with a composer owned by its stream. */
final class ConversationPane extends VBox {
    private final Photon a;
    private final Workspace w;
    final String chat,account;
    final ListView<String> rows=new ListView<>();
    final TextArea input=new TextArea();
    private final TextField search=new TextField();
    private final Label count=new Label();
    private final Button reply;
    private final HBox composer;
    private final Set<String> collapsed=new HashSet<>();
    private final boolean discussion;
    private Stage window;

    ConversationPane(Photon app,String id){
        super(7);
        a=app;w=a.w;chat=id;account=w.account();discussion=!w.d.parent(chat).isEmpty();
        getStyleClass().add("inspector");setPadding(new Insets(10));setPrefWidth(350);setMinWidth(290);
        Label heading=a.title(discussion?w.get("type."+chat):a.name(chat));
        heading.setMinWidth(0);heading.setTooltip(new Tooltip(w.d.path(chat)));
        getChildren().add(a.row(heading,count,a.gap(),
            a.icon("panel_left","Открыть в основном окне",()->{close();a.go(chat,"");}),
            a.icon("x","Закрыть",this::close)));
        String post=w.get("post."+chat);
        if(!post.isEmpty()){
            Button source=a.btn("",()->{if(w.d.accessible(post)){close();a.go(w.get("origin."+post),post);}});
            source.setText(w.d.accessible(post)?a.pages.summary(post):"Исходное сообщение удалено");
            source.setMaxWidth(Double.MAX_VALUE);source.setWrapText(true);source.getStyleClass().addAll("reply","thread-source");
            source.setId("thread-source");getChildren().add(source);
        }
        search.setPromptText("Найти сообщение");search.setMinWidth(60);HBox.setHgrow(search,Priority.ALWAYS);
        search.textProperty().addListener((o,b,v)->refresh());
        HBox filters=a.row(search);
        if(discussion){
            ComboBox<String> order=new ComboBox<>();order.getItems().addAll("По времени","Новые","Популярные");
            order.setValue(w.value("discussionOrder."+chat,"По времени"));order.setPrefWidth(134);
            order.setOnAction(e->{w.set("discussionOrder."+chat,order.getValue());a.save();refresh();});
            filters.getChildren().add(order);
            CheckBox watch=new CheckBox("Подписка на ответы");watch.setSelected(w.flag("sub."+chat));
            watch.setOnAction(e->{w.set("sub."+chat,watch.isSelected()?"1":"");a.save();});
            getChildren().add(watch);
        }
        rows.setPlaceholder(a.dim("Пока нет сообщений"));VBox.setVgrow(rows,Priority.ALWAYS);
        rows.setCellFactory(view->new ListCell<>(){
            {setMinWidth(0);prefWidthProperty().bind(view.widthProperty().subtract(14));}
            @Override protected void updateItem(String m,boolean empty){
                super.updateItem(m,empty);setGraphic(null);
                if(empty||!valid()||!w.d.accessible(m))return;
                VBox row=a.col();if(discussion)row.getStyleClass().add("thread-reply");row.setPadding(new Insets(6,4,8,4));row.setSpacing(3);
                row.setMinWidth(0);row.prefWidthProperty().bind(widthProperty().subtract(8));
                Button respond=a.icon("reply","Ответить",()->{
                    if(valid()&&w.d.writable(chat)){w.d.reply(chat,m,"");a.syncDraft(chat);a.save();input.requestFocus();}
                });
                respond.setDisable(!w.d.writable(chat));
                Label who=a.cls(a.label(w.get("author."+m)),"signal");who.setMinWidth(0);
                HBox top=a.row(who,a.dim(w.time(m,"dd.MM HH:mm")),a.gap(),respond);
                row.getChildren().add(top);
                String ref=w.get("reply."+m);
                if(!ref.isEmpty()){
                    Button quote=a.cls(a.btn(w.d.quote(m),()->jump(ref)),"reply");
                    quote.setMaxWidth(Double.MAX_VALUE);row.getChildren().add(quote);
                }
                if(!w.get("heading."+m).isBlank())row.getChildren().add(a.title(w.get("heading."+m)));
                row.getChildren().add(a.emoji.text(w.title(m)));
                List<String> files=w.list("files."+m);
                for(int i=0;i<files.size();i++){
                    int slot=i;Button file=a.btn(w.title(files.get(i)),()->{if(valid()&&w.d.accessible(m))a.attachments.gallery(m,slot);});
                    file.setMaxWidth(Double.MAX_VALUE);row.getChildren().add(file);
                }
                if(!w.get("audio."+m).isEmpty())row.getChildren().add(a.item("play","Прослушать",()->Voice.play(a,w.get("audio."+m))));
                if(!w.get("video."+m).isEmpty())row.getChildren().add(a.item("video","Смотреть",()->Player.open(a,w.get("video."+m),true)));
                if(!w.reactions(m).isEmpty())row.getChildren().add(a.emoji.reactions(m));
                if(discussion&&children.contains(m)&&search.getText().isBlank()){
                    row.getChildren().add(a.btn(collapsed.contains(m)?"Развернуть ответы":"Свернуть ответы",()->{
                        if(!collapsed.remove(m))collapsed.add(m);refresh();
                    }));
                }
                setGraphic(row);
            }
        });
        reply=a.cls(a.btn("",()->{w.set("reply."+chat,"");w.set("quote."+chat,"");a.syncDraft(chat);a.save();}),"reply");
        reply.setMaxWidth(Double.MAX_VALUE);
        input.setPromptText(discussion?"Ответить…":"Сообщение…");input.setWrapText(true);input.setStyle("-fx-font-size:"+a.composerFont()+"px;");input.setPrefRowCount(2);
        input.setMinWidth(40);HBox.setHgrow(input,Priority.ALWAYS);
        input.textProperty().addListener((o,b,t)->{
            if(valid()&&!t.equals(w.get("draft."+chat))){w.set("draft."+chat,t);a.syncDraft(chat);a.delay.playFromStart();}
        });
        input.addEventFilter(KeyEvent.KEY_PRESSED,e->{
            if(e.getCode()==KeyCode.ENTER&&!e.isShiftDown()&&w.flag("ctrlEnter")==e.isControlDown()){e.consume();send();}
        });
        composer=a.cls(a.row(input,a.icon("send","Отправить",this::send)),"compose");
        getChildren().addAll(filters,rows,reply,composer);
        refresh();if(w.get("discussionOrder."+chat).isEmpty())rows.scrollTo(Math.max(0,rows.getItems().size()-1));
    }
    private final Set<String> children=new HashSet<>();
    boolean valid(){return w.account().equals(account)&&w.d.visible(chat);}
    void sync(){
        if(!valid())return;
        if(!w.get("draft."+chat).equals(input.getText()))input.setText(w.get("draft."+chat));
        String target=w.get("reply."+chat);
        reply.setVisible(w.d.accessible(target));reply.setManaged(reply.isVisible());
        reply.setText("×  "+w.d.quote(chat));
    }
    void refresh(){
        if(!valid()){close();return;}
        sync();composer.setDisable(!w.d.writable(chat));
        String post=w.get("post."+chat);
        if(!post.isEmpty()&&!w.d.accessible(post)&&lookup("#thread-source") instanceof Button source)source.setText("Исходное сообщение удалено");
        List<String> ids=w.messages(chat,search.getText(),"");
        count.setText(""+ids.size());
        children.clear();for(String m:ids)children.add(w.get("reply."+m));
        if(search.getText().isBlank()&&!collapsed.isEmpty())ids.removeIf(m->w.d.folded(m,collapsed));
        rows.getItems().setAll(ids);rows.refresh();
    }
    void jump(String id){
        if(!valid()||!w.d.accessible(id))return;
        collapsed.clear();search.clear();refresh();rows.scrollTo(id);rows.getSelectionModel().select(id);
    }
    void send(){
        if(!valid()||!w.d.writable(chat)||input.getText().isBlank())return;
        String m=w.send(chat,"Я",input.getText());w.set("silent."+m,w.get("silent."+chat));
        a.syncDraft(chat);a.save();jump(m);
        if(chat.equals(a.current())&&(a.voice==null||!a.voice.active()))a.draw();
        else if(a.history!=null)a.history.refresh();
        input.requestFocus();
    }
    void showWindow(){
        window=new Stage();window.initOwner(a.stage);window.setTitle("Фотон · "+w.d.path(chat));
        Scene scene=new Scene(this,500,620);scene.getStylesheets().addAll(a.stage.getScene().getStylesheets());
        if(w.flag("light"))getStyleClass().add("light");
        window.setScene(scene);window.setMinWidth(360);window.setMinHeight(440);
        window.setOnHidden(e->a.windows.remove(chat,this));window.show();
    }
    void focus(){if(window!=null){window.setIconified(false);window.toFront();}input.requestFocus();}
    void close(){
        if(window!=null)window.close();
        else if(a.root.getRight()==this){a.closeRight();}
    }
}
