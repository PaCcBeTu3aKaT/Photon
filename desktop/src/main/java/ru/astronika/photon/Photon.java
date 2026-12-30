package ru.astronika.photon;

import javafx.application.*;
import ru.astronika.photon.ui.navigation.*;
import ru.astronika.photon.ui.conversation.*;
import ru.astronika.photon.ui.theme.Theme;
import ru.astronika.photon.ui.media.EmojiAppearance;
import ru.astronika.photon.ui.animation.*;
import ru.astronika.photon.ui.animation.Motion;
import javafx.stage.*;
import javafx.scene.*;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.scene.image.*;
import javafx.scene.input.*;
import javafx.geometry.*;
import javafx.animation.PauseTransition;
import javafx.util.Duration;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;
import java.io.File;
import javax.imageio.ImageIO;
import javafx.embed.swing.SwingFXUtils;

public final class Photon extends Application {
    Workspace w;
    Workspace.Store db;
    Path mediaRoot;
    WorkspaceWriter writer;
    final BorderPane root=new BorderPane();
    final ExecutorService io=Executors.newSingleThreadExecutor();
    final PauseTransition delay=new PauseTransition(Duration.millis(280));
    final Set<String> expanded=new HashSet<>(),selected=new HashSet<>();
    Path media;
    ListView<String> history;
    boolean selecting;
    double panelWidth=294;
    Image symbols;
    ChatEmoji emoji;
    Voice voice;
    javax.sound.sampled.Clip clip;
    Stage stage;
    boolean servers,archive,hide,smoke=Boolean.getBoolean("photon.smoke");
    String server="",tab="",filter="",query="",tag="",page="",call="";
    TextArea field;
    FxPages panels;
    Pages pages;
    Attachments attachments;
    final ExecutorService work=Executors.newFixedThreadPool(2);
    final javafx.animation.Timeline scheduler=new javafx.animation.Timeline();
    boolean forced,clean;
    final Map<String,ConversationPane> windows=new HashMap<>();
    Button mainReply;
    private VBox railView, navView;
    private String folder="";
    private final SlidePane centerSlide=new SlidePane();
    private SlidePane navSlide;
    private HBox navSlot;
    private final WidthMotion leftMotion=new WidthMotion(),rightMotion=new WidthMotion();
    private final Pane overlay=new Pane();
    private final StackPane sceneRoot=new StackPane(root,overlay);
    private boolean navVisible;

    private NavigationList navList;
    private Label navTitle;
    private Button archiveBack;
    private ConnectionState connection=ConnectionState.LOCAL;
    private String renderedPage="";
    private Region tabIndicator;
    private javafx.animation.Timeline tabAnimation;
    private void updateTabIndicator(HBox tabs,boolean animated){
        if(tabIndicator==null)return;
        Node active=tabs.getChildren().stream().filter(n->Objects.equals(tab,n.getUserData())).findFirst().orElse(null);
        if(active==null)return;
        tabs.applyCss();tabs.layout();
        double x=active.getBoundsInParent().getMinX()+3,width=Math.max(0,active.getBoundsInParent().getWidth()-6);
        if(tabAnimation!=null)tabAnimation.stop();
        int ms=animated?Motion.millis(w,"navigation",220):0;
        if(ms<=0){tabIndicator.setTranslateX(x);tabIndicator.setPrefWidth(width);tabIndicator.resize(width,2);return;}
        Region marker=tabIndicator;
        tabAnimation=new javafx.animation.Timeline(new javafx.animation.KeyFrame(Duration.millis(ms),new javafx.animation.KeyValue(marker.translateXProperty(),x,javafx.animation.Interpolator.EASE_BOTH),new javafx.animation.KeyValue(marker.prefWidthProperty(),width,javafx.animation.Interpolator.EASE_BOTH)));
        tabAnimation.play();
    }
    private VBox mediaHost;
    private Button mediaToggle;
    private String mediaType="Эмодзи";
    private ContextMenu shownMenu;
    void connection(ConnectionState state){connection=state;updateNavigationTitle(false);}
    private void updateNavigationTitle(boolean back){
        if(navTitle==null)return;
        String next=connection.title(archive?"Архив":folder.isEmpty()?"Фотон":w.title(folder));
        if(!navTitle.getText().equals(next)){navTitle.setText(next);FxMotion.enter(navTitle,w,"title",180,back?-12:12,0);}
        if(archiveBack!=null){archiveBack.setVisible(archive||!folder.isEmpty());archiveBack.setManaged(archiveBack.isVisible());}
    }
    private void toggleArchive(){
        if(!folder.isEmpty()){folder="";archive=false;}else{archive=!archive;tab="";}
        query="";updateNavigationTitle(!archive);
        if(navView!=null){
            TextField search=(TextField)navView.getProperties().get("search");if(search!=null)search.clear();
            Object strip=navView.getProperties().get("tabs");if(strip instanceof ScrollPane sp){sp.setVisible(!archive);sp.setManaged(!archive);if(sp.getContent() instanceof Pane wrap&&wrap.getChildren().get(0) instanceof HBox tabs){for(Node n:tabs.getChildren()){n.getStyleClass().remove("active");if(!archive&&tab.equals(n.getUserData()))cls(n,"active");}updateTabIndicator(tabs,false);}}
            refreshSidebar(archive?1:-1,"folders");
        }else draw();save();
    }
    private void enterFolder(String id){folder=id;query="";if(navView!=null&&navView.getProperties().get("search") instanceof TextField search&&!search.getText().isEmpty())search.clear();updateNavigationTitle(false);refreshSidebar(1,"folders");save();}
    private void systemFolder(String id){if(id.equals("archive"))toggleArchive();else if(id.equals("saved"))open("saved");else panels.show(pages::feeds);}
    void forwardMessages(List<String> ids){
        if(ids.isEmpty())return;
        MessageDialogs.forward(w,ids,this::style).ifPresent(r->panels.guard(()->{
            w.forwardMany(ids,r.recipients(),r.comment(),r.hideAuthor());selecting=false;selected.clear();draw();save();
        }));
    }
    void deleteMessages(List<String> ids){
        if(ids.isEmpty())return;
        if(current().equals("saved")&&ids.stream().anyMatch(id->!w.get("origin."+id).equals("saved"))){info("Избранное","Для сохранённых ссылок используйте «Убрать из избранного», чтобы не удалить исходные сообщения.");return;}
        MessageDialogs.delete(w,ids,this::style).ifPresent(all->panels.guard(()->{
            w.deleteMessages(ids,all);selecting=false;selected.clear();draw();save();
        }));
    }
    void toggleMedia(){
        if(mediaHost==null)return;
        if(mediaHost.isVisible()){closeMedia();return;}
        showMedia(mediaType);
    }
    void closeMedia(){
        if(mediaHost!=null){mediaHost.getChildren().clear();mediaHost.setVisible(false);mediaHost.setManaged(false);}
        if(mediaToggle!=null)mediaToggle.getStyleClass().remove("active");
    }
    void showMedia(String type){
        if(mediaHost==null||field==null)return;
        mediaType=type;
        HBox tabs=row();tabs.setSpacing(3);
        for(String label:List.of("Эмодзи","Стикеры","GIF")){
            Button b=btn(label,()->showMedia(label));if(type.equals(label))cls(b,"active");tabs.getChildren().add(b);
        }
        tabs.getChildren().addAll(gap(),icon("x","Закрыть",this::closeMedia));
        Node content=type.equals("Эмодзи")?emoji.content(null,this::closeMedia):attachments.shelfContent(current(),type,this::closeMedia);
        mediaHost.getChildren().setAll(tabs,content);boolean opening=!mediaHost.isVisible();mediaHost.setVisible(true);mediaHost.setManaged(true);
        if(mediaToggle!=null&&!mediaToggle.getStyleClass().contains("active"))cls(mediaToggle,"active");
        if(opening)FxMotion.enter(mediaHost,w,"media",200,0,9);
    }

    private final HBox leftPane=new HBox();
    private String renderedChat="",renderedAccount="",firstUnread="";
    private ListView<String> mountedHistory;
    private StackPane historyPane;
    private Button latestButton;
    private List<NavigationData.Entry> navigationEntries(){return server.isEmpty()?NavigationData.folderView(w,tab,archive,query,folder):NavigationData.rooms(w,server);}
    private void refreshSidebar(){if(navList!=null)navList.replace(navigationEntries());}
    private void refreshSidebar(int direction,String category){
        if(navSlide==null){refreshSidebar();return;}
        navList=new NavigationList(this::navigationRow);navList.replace(navigationEntries());navSlide.show(navList,w,category,direction);
    }
    void openRight(Region panel,double requested){
        closeReaction();Node old=root.getRight();double from=old==null?0:old.getBoundsInParent().getWidth();
        double width=root.getWidth()>1?root.getWidth():1100;
        double left=leftPane.getWidth()>1?leftPane.getWidth():350;
        double target=Math.min(requested,Math.max(230,width-left-320));
        root.setRight(panel);rightMotion.move(panel,from,target,w,()->{});
    }
    void closeRight(){
        if(root.getRight() instanceof Region r)rightMotion.move(r,r.getWidth(),0,w,()->{if(root.getRight()==r)root.setRight(null);});
    }
    void closeReaction(){overlay.getChildren().clear();}
    void showReactions(String msg){
        if(history==null)return;
        if(!overlay.getChildren().isEmpty()){closeReaction();return;}
        ScrollPane content=scroll(emoji.content(msg,this::closeReaction));content.setPrefViewportHeight(Math.min(415,Math.max(250,overlay.getHeight()-100)));
        VBox panel=cls(col(row(title("Реакции"),gap(),icon("x","Закрыть",this::closeReaction)),content),"reaction-popover");
        panel.setMaxSize(Region.USE_PREF_SIZE,Region.USE_PREF_SIZE);overlay.getChildren().setAll(panel);panel.applyCss();panel.autosize();
        Node anchor=history.lookupAll(".list-cell").stream().filter(n->n instanceof ListCell<?> cell&&msg.equals(cell.getItem())).findFirst().orElse(history);
        Bounds bounds=overlay.sceneToLocal(anchor.localToScene(anchor.getBoundsInLocal()));
        double width=panel.prefWidth(-1),height=panel.prefHeight(width);
        panel.resizeRelocate(Math.max(8,Math.min(bounds.getMaxX()-width-12,overlay.getWidth()-width-8)),Math.max(8,Math.min(bounds.getMinY()-height-8,overlay.getHeight()-height-8)),width,height);
        FxMotion.enter(panel,w,"menus",180,0,8);
    }
    void refreshConversation(boolean bottom){
        if(!page.isEmpty()||history==null||!renderedChat.equals(current())||!renderedAccount.equals(w.account())||voice!=null&&voice.active()){
            change();return;
        }
        String c=current();
        var items=w.messages(c,filter,tag);
        if(!history.getItems().equals(items))history.getItems().setAll(items);
        else history.refresh();
        if(bottom&&!items.isEmpty()){
            history.scrollTo(items.size()-1);
            w.set("anchor."+c,"");
        }
        syncDraft(c);
        refreshSidebar();
        for(var pane:List.copyOf(windows.values()))pane.refresh();
        save();
    }
    void detach(String c){
        if(!w.d.visible(c)||w.d.feed(c))return;
        if(!windows.containsKey(c)){
            ConversationPane view=new ConversationPane(this,c);
            windows.put(c,view);view.showWindow();
        }
        windows.get(c).focus();
    }
    void discuss(String m){
        String c=w.d.thread(m);if(!w.d.visible(c))return;
        panels.stack.clear();w.d.read(c);save();
        if(history!=null)history.refresh();
        openRight(new ConversationPane(this,c),350);
    }
    void syncDraft(String c){
        if(windows.containsKey(c))windows.get(c).sync();
        if(root.getRight() instanceof ConversationPane pane&&pane.chat.equals(c))pane.sync();
        if(current().equals(c)&&page.isEmpty()&&field!=null&&field.getScene()!=null){
            String draft=w.get("draft."+c);
            if(!draft.equals(field.getText()))field.setText(draft);
            if(mainReply!=null){
                mainReply.setManaged(w.d.accessible(w.get("reply."+c)));mainReply.setVisible(mainReply.isManaged());
                mainReply.setText("   ×   Ответ   "+w.d.quote(c));
            }
        }
    }
    void go(String c,String m){
        if(!w.d.visible(c)||!m.isEmpty()&&!w.d.accessible(m))return;
        server=w.d.server(c);open(c);
        if(!m.isEmpty())jump(m);
    }
    void shortcut(String c){
        if(w.list("servers").contains(c))enter(c);
        else if(w.list("tags").contains(c)){go("saved","");tag=c;draw();}
        else if(w.list("queries").contains(c))panels.search(w.get("scope."+c),w.title(c));
        else go(c,"");
    }
    void palette(){
        Dialog<Void> dialog=new Dialog<>();style(dialog);dialog.setTitle("Быстрый переход");
        TextField search=new TextField();search.setPromptText("Чаты, люди, комнаты или действия");
        ListView<String> choices=new ListView<>();choices.setPrefSize(440,340);
        LinkedHashMap<String,Runnable> items=new LinkedHashMap<>();
        items.put("Поиск по сообщениям",()->panels.search("",search.getText()));
        items.put("Входящие",()->panels.show(()->pages.inbox("")));
        items.put("Настройки",()->{page="Настройки";draw();});
        items.put("Фотон · все действия",()->panels.show(pages::home));
        for(String c:w.list("recent"))if(w.d.visible(c))items.put("Недавние   ·   "+w.d.path(c),()->go(c,""));
        for(String c:w.d.streams()){
            String title=w.d.path(c)+"   "+w.get("handle."+c);
            while(items.containsKey(title))title+=" ·";
            items.put(title,()->go(c,""));
        }
        for(String id:w.list("servers"))items.put("Сервер   ·   "+w.title(id),()->enter(id));
        Runnable refresh=()->{
            choices.getItems().setAll(items.keySet().stream().filter(k->Search.norm(k).contains(Search.norm(search.getText()))).toList());
            choices.getSelectionModel().selectFirst();
        };
        Runnable choose=()->{var action=items.get(choices.getSelectionModel().getSelectedItem());if(action!=null){dialog.close();action.run();}};
        search.textProperty().addListener((o,b,c)->refresh.run());refresh.run();
        search.setOnAction(e->choose.run());search.setOnKeyPressed(e->{if(e.getCode()==KeyCode.DOWN)choices.requestFocus();});
        choices.setOnMouseClicked(e->choose.run());choices.setOnKeyPressed(e->{if(e.getCode()==KeyCode.ENTER)choose.run();});
        dialog.getDialogPane().setContent(col(search,choices));dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);dialog.showAndWait();
    }
    public void start(Stage window)throws Exception{
        stage=window;Theme.loadFonts();
        Path base=smoke?Files.createTempDirectory("photon"):Path.of(System.getProperty("user.home"),".photon");
        db=new ProfileStore(new Database(base.resolve("mock.db")),id->new Database(base.resolve("profile-"+id+".db"))).withMedia(base.resolve("media").toFile());
        w=new Workspace(db.read());if(w.number("panelWidth")>0)panelWidth=w.number("panelWidth");
        mediaRoot=Files.createDirectories(base.resolve("media"));
        ProfileStore.migrateMedia(w,mediaRoot.toFile());media=ProfileStore.directory(mediaRoot.toFile(),w.account()).toPath();
        w.onUnusedAudio(key->{if(clip!=null){clip.close();clip=null;}});
        emoji=new ChatEmoji(this);panels=new FxPages(this);pages=panels.pages;attachments=new Attachments(this);
        symbols=new Image(getClass().getResourceAsStream("/icons.png"));
        writer=new WorkspaceWriter(io,db,ex->Platform.runLater(()->info("Ошибка записи",ex.toString())));
        window.setTitle("Фотон   ·   Локальный макет");
        overlay.setPickOnBounds(false);root.getStyleClass().add("root");root.setCenter(centerSlide);Scene scene=new Scene(sceneRoot,1100,690);
        scene.addEventFilter(MouseEvent.MOUSE_PRESSED,e->{if(!overlay.getChildren().isEmpty()&&e.getTarget() instanceof Node n){while(n!=null&&n!=overlay)n=n.getParent();if(n==null)closeReaction();}});
        scene.getStylesheets().add(getClass().getResource("/photon.css").toExternalForm());
        window.setScene(scene);window.setMinWidth(840);window.setMinHeight(560);
        delay.setOnFinished(e->save());
        scene.addEventFilter(KeyEvent.KEY_PRESSED,e->{
            if(voice!=null&&voice.active())return;
            if(e.isShortcutDown()&&e.getCode()==KeyCode.K)palette();
            else if(e.isShortcutDown()&&e.getCode()==KeyCode.I)panels.show(()->pages.inbox(""));
            else if(e.isShortcutDown()&&e.getCode()==KeyCode.F)find();
            else if(e.getCode()==KeyCode.ESCAPE&&!overlay.getChildren().isEmpty())closeReaction();
            else if(e.getCode()==KeyCode.ESCAPE&&root.getRight()!=null)panels.close();
            else return;e.consume();
        });
        draw();window.show();
        root.widthProperty().addListener((o,old,v)->layoutPanels());
        scheduler.getKeyFrames().add(new javafx.animation.KeyFrame(Duration.seconds(5),e->{
            if((voice==null||!voice.active())&&pages.ed.tick(System.currentTimeMillis())>0)change();
        }));scheduler.setCycleCount(-1);scheduler.play();
        if(smoke)Platform.runLater(this::test);
    }
    void save(){
        writer.request(w);
    }
    public void stop(){scheduler.stop();work.shutdownNow();if(voice!=null)voice.discard();if(clip!=null)clip.close();delay.stop();if(w!=null)save();io.shutdown();}
    void change(){delay.playFromStart();draw();}
    <T extends Node>T cls(T n,String css){n.getStyleClass().add(css);return n;}
    Label label(String t){return new Label(t);}
    Label dim(String t){return cls(label(t),"caption");}
    Label title(String t){return cls(label(t),"heading");}
    HBox row(Node... nodes){HBox h=new HBox(8,nodes);h.setAlignment(Pos.CENTER_LEFT);return h;}
    Region gap(){Region g=new Region();HBox.setHgrow(g,Priority.ALWAYS);return g;}
    VBox col(Node... nodes){return new VBox(7,nodes);}
    ScrollPane scroll(Node n){ScrollPane s=new ScrollPane(n);s.setFitToWidth(true);s.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);VBox.setVgrow(s,Priority.ALWAYS);return s;}
    Button btn(String t,Runnable run){Button b=new Button(t);b.setOnAction(e->run.run());return b;}
    ImageView symbol(String key,int size){
        ImageView v=new ImageView(symbols);
        v.setViewport(new Rectangle2D(IconSheet.offset(key),w.flag("phosphor")?48:0,48,48));
        v.setFitWidth(size);v.setFitHeight(size);
        if(w.flag("light"))v.setEffect(new javafx.scene.effect.ColorAdjust(0,0,-0.6,0));
        return v;
    }
    Button icon(String key,String hint,Runnable run){
        Button b=btn("",run);b.setGraphic(symbol(key,20));
        b.setTooltip(new Tooltip(hint));b.setAccessibleText(hint);b.setMinSize(38,38);return b;
    }
    Button item(String k,String t,Runnable run){
        Button b=icon(k,t,run);b.setText(t);b.setGraphicTextGap(10);b.setMaxWidth(Double.MAX_VALUE);b.setAlignment(Pos.CENTER_LEFT);return b;
    }
    void style(Dialog<?> d){d.initOwner(stage);d.getDialogPane().getStylesheets().addAll(stage.getScene().getStylesheets());if(w.flag("light"))cls(d.getDialogPane(),"light");d.setHeaderText(null);
        Runnable localize=()->{for(ButtonType t:d.getDialogPane().getButtonTypes())if(d.getDialogPane().lookupButton(t) instanceof Button b){
            if(t==ButtonType.CLOSE)b.setText("Закрыть");else if(t==ButtonType.CANCEL)b.setText("Отмена");else if(t==ButtonType.OK)b.setText("Готово");else if(t==ButtonType.YES)b.setText("Да");else if(t==ButtonType.NO)b.setText("Нет");}};
        d.getDialogPane().getButtonTypes().addListener((javafx.collections.ListChangeListener<ButtonType>)c->localize.run());localize.run();}
    void info(String t,String msg){Alert d=new Alert(Alert.AlertType.INFORMATION,msg,ButtonType.OK);d.setTitle(t);style(d);d.showAndWait();}
    void ask(String t,String initial,Consumer<String> done){
        TextInputDialog d=new TextInputDialog(initial);d.setTitle(t);style(d);d.setContentText(t);
        d.showAndWait().map(String::trim).filter(x->!x.isEmpty()).ifPresent(x->{done.accept(x);change();});
    }
    MenuItem act(String name,Runnable r){MenuItem m=new MenuItem(name);m.setOnAction(e->panels.guard(()->{r.run();if(root.getRight() instanceof ScrollPane||root.getRight() instanceof ConversationPane)save();else change();}));return m;}
    ContextMenu popup(Node n,MenuItem... a){ContextMenu c=new ContextMenu(a);if(w.flag("light"))c.getStyleClass().add("light");n.setOnContextMenuRequested(e->{c.show(n,e.getScreenX(),e.getScreenY());e.consume();});return c;}
    Button menu(String icon,String name,Supplier<ContextMenu> maker){
        Button b=icon(icon,name,()->{});
        final ContextMenu[] current={null};final long[] dismissed={0};
        b.setOnAction(e->{
            if(current[0]!=null&&current[0].isShowing()){current[0].hide();return;}
            if(System.nanoTime()-dismissed[0]<180_000_000L){dismissed[0]=0;return;}
            if(shownMenu!=null)shownMenu.hide();
            ContextMenu c=maker.get();current[0]=shownMenu=c;
            if(w.flag("light"))c.getStyleClass().add("light");
            c.setOnAutoHide(ev->{if(b.isHover())dismissed[0]=System.nanoTime();});
            c.setOnHidden(ev->{b.getStyleClass().remove("menu-button");if(shownMenu==c)shownMenu=null;});
            cls(b,"menu-button");c.show(b,Side.BOTTOM,0,0);
            FxMotion.enter(c.getScene().getRoot(),w,"menus",150,0,-5);
        });return b;
    }
    void drag(Node n,String key,String id){
        n.setOnDragDetected(e->{Dragboard db=n.startDragAndDrop(TransferMode.MOVE);ClipboardContent c=new ClipboardContent();c.putString(key+":"+id);db.setContent(c);e.consume();});
        n.setOnDragOver(e->{String s=e.getDragboard().getString();if(s!=null&&(s.startsWith(key+":")||key.equals("folders")&&s.startsWith("chats:")))e.acceptTransferModes(TransferMode.MOVE);e.consume();});
        n.setOnDragEntered(e->{if(e.getDragboard().hasString()&&key.equals("folders")&&e.getDragboard().getString().startsWith("chats:"))cls(n,"drop-target");});
        n.setOnDragExited(e->n.getStyleClass().remove("drop-target"));
        n.setOnDragDropped(e->{String[] p=e.getDragboard().getString().split(":",2);if(p[0].equals(key))w.move(key,p[1],id);else if(key.equals("folders")&&p[0].equals("chats"))NavigationData.moveToFolder(w,p[1],id);e.setDropCompleted(true);e.consume();n.getStyleClass().remove("drop-target");refreshSidebar();save();});
    }
    String current(){return w.get(server.isEmpty()?"current":"room."+server);}
    void open(String c){
        panels.live.disconnect();
        if(!c.isEmpty()&&!w.d.visible(c))return;
        if(c.equals(renderedChat)&&w.account().equals(renderedAccount)&&page.isEmpty()&&renderedPage.isEmpty()&&c.equals(current()))return;
        if(!c.isEmpty()){w.first("recent",c,12);firstUnread=w.list("unread."+c).stream().findFirst().orElse("");w.set("jump."+c,firstUnread);w.d.read(c);}
        selecting=false;selected.clear();expanded.clear();page="";filter=tag="";w.set(server.isEmpty()?"current":"room."+server,c);change();}
    void home(){server=page="";hide=false;open(w.get("current"));}
    void enter(String s){
        server=s;servers=true;hide=false;
        String c=current();
        if(c.isEmpty()||!w.d.visible(c)||w.flag("hidden."+c))c=w.list("rooms."+s).stream().filter(id->!w.flag("hidden."+id)&&w.d.visible(id)).findFirst().orElse("");
        open(c);
    }
    void draw(){
        if(voice!=null&&voice.active())return;
        boolean preserve=field!=null&&renderedChat.equals(current())&&renderedAccount.equals(w.account())&&page.isEmpty();
        boolean focused=preserve&&field.isFocused();
        int anchor=preserve?field.getAnchor():0,caret=preserve?field.getCaretPosition():0;
        boolean transition=!renderedChat.equals(current())||!renderedPage.equals(page);
        if(shownMenu!=null)shownMenu.hide();
        closeReaction();closeRight();mainReply=null;field=null;voice=null;history=null;mountedHistory=null;mediaHost=null;mediaToggle=null;navTitle=null;archiveBack=null;
        for(var pane:List.copyOf(windows.values()))pane.refresh();
        sceneRoot.getStyleClass().remove("light");root.getStyleClass().remove("light");if(w.flag("light")){cls(sceneRoot,"light");cls(root,"light");}
        root.setStyle("-fx-font-size:"+(w.flag("large")?16:14)+"px;");
        leftMotion.stop();railView=null;navView=null;navList=null;navSlide=null;navSlot=null;leftPane.getChildren().clear();
        layoutPanels();
        List<String> order=w.list("chats");
        int direction=order.indexOf(current())>=order.indexOf(renderedChat)?1:-1;
        if(!w.account().equals(renderedAccount))direction=0;
        centerSlide.show(page.isEmpty()?conversation():settings(),w,"navigation",transition?direction:0);
        renderedChat=current();renderedAccount=w.account();renderedPage=page;
        if(focused&&field!=null){TextArea editor=field;Platform.runLater(()->{
            if(field==editor){editor.requestFocus();int length=editor.getLength();editor.selectRange(Math.min(anchor,length),Math.min(caret,length));}
        });}
    }
    void layoutPanels(){
        if(voice!=null&&voice.active())return;
        double width=root.getWidth()>1?root.getWidth():1100;
        boolean reading=page.isEmpty()&&w.flag("reading."+current());
        boolean showNav=!hide&&!page.equals("Настройки")&&(!reading||forced)&&(!w.get("navMode").equals("Авто")||forced||width>=1090);
        boolean showRail=(!reading||forced)&&(!w.get("railMode").equals("Авто")||forced||width>=980);
        List<Node> desired=new ArrayList<>();
        if(showRail){if(railView==null)railView=rail();desired.add(railView);}
        boolean created=navSlot==null;
        if(created){
            navView=nav();navView.setMinWidth(0);HBox.setHgrow(navView,Priority.ALWAYS);
            Region separator=new Region();separator.getStyleClass().add("panel-grip");separator.setPrefWidth(4);separator.setCursor(Cursor.H_RESIZE);
            separator.setOnMouseDragged(e->{double x=navSlot.localToScene(0,0).getX();leftMotion.stop();navSlot.setPrefWidth(Math.max(215,Math.min(425,e.getSceneX()-x)));});
            separator.setOnMouseReleased(e->{w.set("navWidth",""+(int)navSlot.getWidth());save();});
            navSlot=new HBox(navView,separator);navSlot.setMinWidth(0);
        }
        int size=(int)w.number("navWidth");
        double target=showNav?(w.get("navMode").equals("Компактно")?236:Math.min(Math.max(215,size==0?295:size),Math.max(215,width-465))):0;
        navVisible=showNav;navSlot.setMouseTransparent(!showNav);desired.add(navSlot);
        if(!leftPane.getChildren().equals(desired))leftPane.getChildren().setAll(desired);
        if(root.getLeft()!=leftPane)root.setLeft(leftPane);
        HBox slot=navSlot;leftMotion.move(slot,created?target:slot.getWidth(),target,w,()->{});
    }
    void resetAccount(){
        for(var pane:List.copyOf(windows.values()))pane.close();
        try{media=ProfileStore.directory(mediaRoot.toFile(),w.account()).toPath();}
        catch(java.io.IOException e){info("Не удалось открыть хранилище",e.getMessage());stage.close();return;}
        emoji.clearCache();
        panelWidth=w.number("panelWidth")>0?w.number("panelWidth"):294;
        if(clip!=null){clip.close();clip=null;}
        panels.live.disconnect();folder="";tab=query=call="";archive=false;server="";panels.stack.clear();home();
    }
    Button badge(String text,String tip,Runnable r){
        Button b=cls(btn(text.isEmpty()?"?":text.substring(0,1).toUpperCase(Locale.ROOT),r),"avatar");b.setPrefSize(40,40);b.setMinSize(40,40);b.setTooltip(new Tooltip(tip));return b;
    }
    Button avatar(String key,String name,String hint,Runnable action){
        Button b=badge(name,hint,action);
        String mediaId=w.get(key);
        if(!mediaId.isEmpty()&&mediaId.matches("[0-9a-f-]{36}[.]png")){
            Image image=new Image(media.resolve(mediaId).toUri().toString(),96,96,true,true,true);
            ImageView v=new ImageView(image);
            v.setFitWidth(38);v.setFitHeight(38);v.setClip(new javafx.scene.shape.Circle(19,19,19));
            b.setGraphic(v);b.setText("");b.setPadding(Insets.EMPTY);b.setAccessibleText(hint);
            image.errorProperty().addListener((o,old,failed)->{if(failed){b.setGraphic(null);b.setText(name.isEmpty()?"?":name.substring(0,1));}});
        }
        return b;
    }
    void accountMenu(Button anchor){
        ContextMenu menu=new ContextMenu();
        menu.getItems().add(act("Профиль",()->panels.show(pages::profile)));
        menu.getItems().add(act("Настройки",()->{page="Настройки";draw();}));
        menu.getItems().add(new SeparatorMenuItem());
        for(String id:w.accounts())menu.getItems().add(act((id.equals(w.account())?"✓  ":"")+w.accountName(id)+"    "+w.unread(id),()->{w.switchTo(id);resetAccount();}));
        menu.show(anchor,Side.TOP,0,0);
    }
    void serverIcon(VBox v,String s){
        Button b=avatar("avatar."+s,w.title(s),w.title(s),()->enter(s));if(server.equals(s))cls(b,"active");drag(b,"servers",s);
        Menu folders=new Menu("Папка сервера");folders.getItems().add(act("Без папки",()->w.set("sf."+s,"")));
        for(String f:w.list("serverFolders"))folders.getItems().add(act(w.title(f),()->w.set("sf."+s,f)));
        popup(b,folders,act("Ярлык на панели",()->w.flip("short",s)),act("Переименовать",()->rename(s)));v.getChildren().add(b);
    }
    void rename(String id){ask("Название",w.title(id),x->w.set("title."+id,x));}
    VBox rail(){
        VBox v=cls(col(),"rail");v.setAlignment(Pos.TOP_CENTER);v.setPrefWidth(w.get("railMode").equals("Компактно")?54:62);v.setMinWidth(v.getPrefWidth());
        Button home=icon("messages_square","Сообщения",this::home);
        Button expand=icon("server","Серверы",()->{servers=!servers;draw();});
        cls(server.isEmpty()?home:expand,"active");
        VBox links=col(home,expand);links.setAlignment(Pos.TOP_CENTER);
        if(!w.flag("hideInbox"))links.getChildren().add(icon("bell","Входящие · Ctrl+I",()->panels.show(()->pages.inbox(""))));
        if(servers){
            for(String s:w.list("servers"))if(w.get("sf."+s).isEmpty())serverIcon(links,s);
            for(String f:w.list("serverFolders")){
                Button folder=icon(w.flag("open."+f)?"folder_open":"folder",w.title(f),()->{w.toggle("open."+f);change();});
                popup(folder,act("Переименовать",()->rename(f)));links.getChildren().add(folder);
                if(w.flag("open."+f))for(String s:w.list("servers"))if(w.get("sf."+s).equals(f))serverIcon(links,s);
            }
        }
        for(String c:w.list("short")){
            Button b=badge(name(c),name(c),()->shortcut(c));
            drag(b,"short",c);popup(b,act("Убрать ярлык",()->w.remove("short",c)));links.getChildren().add(b);
        }
        links.getChildren().add(menu("plus","Добавить",()->new ContextMenu(
            act("Все действия",()->panels.show(pages::home)),act("Сервер",()->ask("Название сервера","",n->enter(w.server(n)))),
            act("Папка серверов",()->ask("Название папки","",n->{w.create("serverFolders",n);servers=true;})),
            act("Ярлык избранного",()->w.flip("short","saved")),act("Ярлык ленты",()->w.flip("short","feed")))));
        v.getChildren().add(scroll(links));
        if(!call.isEmpty())v.getChildren().addAll(icon(w.flag("mute")?"mic_off":"mic","Микрофон · макет",()->{w.toggle("mute");change();}),icon("phone_off","Завершить · "+call,()->{call="";draw();}));
        Button profile=avatar("avatar",w.value("nickname",w.get("name")),"Профиль · "+w.get("name"),()->{});
        profile.setOnAction(e->accountMenu(profile));
        v.getChildren().addAll(icon("settings","Настройки",()->{page="Настройки";draw();}),profile);return v;
    }
    String name(String c){return c.equals("saved")?"Избранное":c.equals("feed")?"Наука и технологии":w.title(c);}
    void createChat(String kind){ask("Название","",n->{tab=query="";archive=false;open(w.chat(n,kind));});}
    VBox nav(){
        VBox v=cls(col(),"nav");v.setPrefWidth(295);v.setMinWidth(270);
        if(!server.isEmpty()){
            v.getChildren().addAll(row(title(w.title(server)),gap(),icon("settings","Настройки сервера",()->{page="Сервер";draw();})),dim("КОМНАТЫ"));
            navList=new NavigationList(this::navigationRow);
            navList.replace(NavigationData.rooms(w,server));
            v.getChildren().addAll(navList,item("plus","Создать комнату",()->ask("Комната","",n->open(w.create("rooms."+server,n)))),
                    item("volume_2","Общая голосовая · макет",()->{call=w.title(server);draw();}));
            return v;
        }
        Button add=menu("plus","Создать",()->new ContextMenu(act("Подборки, ленты и архив",()->panels.show(pages::home)),act("Контакт",()->createChat("Контакт")),act("Группа",()->createChat("Группа")),act("Канал",()->createChat("Канал")),act("Папка",()->ask("Название папки","",n->w.create("folders",n))),act("Вкладка",()->ask("Вкладка","",n->w.create("tabs",n)))));
        navTitle=cls(title(connection.title(archive?"Архив":folder.isEmpty()?"Фотон":w.title(folder))),"nav-title");navTitle.setMinWidth(0);
        archiveBack=icon("arrow_left","Назад к чатам",this::toggleArchive);archiveBack.setVisible(archive||!folder.isEmpty());archiveBack.setManaged(archiveBack.isVisible());
        v.getChildren().add(row(archiveBack,navTitle,gap(),icon("search","Быстрый переход · Ctrl+K",this::palette),add));
        TextField search=new TextField(query);search.setPromptText("Поиск по чатам и сообщениям");
        HBox tabs=new HBox(3);
        List<String> groups=w.list("tabs");groups.add(0,"");
        for(String g:groups){
            int count=g.isEmpty()||w.flag("noCount."+g)?0:(int)w.chats(g,false,"").stream().filter(c->!w.get("unread."+c).isEmpty()&&!w.flag("quiet."+c)).count();
            Button b=btn(g.isEmpty()?"Все":(w.get("icon."+g)+" "+w.title(g)+(count==0?"":" "+count)).trim(),()->{
                int direction=groups.indexOf(g)>=groups.indexOf(tab)?1:-1;tab=g;archive=false;folder="";updateNavigationTitle(direction<0);
                for(Node node:tabs.getChildren())node.getStyleClass().remove("active");
                for(Node node:tabs.getChildren())if(g.equals(node.getUserData()))cls(node,"active");
                updateTabIndicator(tabs,true);
                refreshSidebar(direction,"navigation");save();
            });b.setUserData(g);if(tab.equals(g)&&!archive)cls(b,"active");
            if(!g.isEmpty()){if(w.get("color."+g).matches("#[A-Fa-f0-9]{6}"))b.setStyle("-fx-text-fill:"+w.get("color."+g));
                drag(b,"tabs",g);popup(b,act("Правила и порядок",()->panels.show(()->pages.tab(g))),act("Переименовать",()->rename(g)),act("Удалить вкладку",()->{w.remove("tabs",g);tab="";}));}
            tabs.getChildren().add(b);
        }
        navList=new NavigationList(this::navigationRow);
        navSlide=new SlidePane();VBox.setVgrow(navSlide,Priority.ALWAYS);navSlide.show(navList,w,"navigation",0);
        Runnable refresh=this::refreshSidebar;
        search.textProperty().addListener((o,a,b)->{query=b;refresh.run();});refresh.run();
        tabIndicator=cls(new Region(),"tab-indicator");tabIndicator.setManaged(false);tabIndicator.setMouseTransparent(true);tabIndicator.setMinHeight(2);tabIndicator.setPrefHeight(2);
        Region marker=tabIndicator;
        Pane tabWrap=new Pane(tabs,marker){
            @Override protected void layoutChildren(){tabs.resizeRelocate(0,0,tabs.prefWidth(-1),Math.max(28,getHeight()-3));marker.resizeRelocate(0,getHeight()-3,marker.getPrefWidth(),2);}
            @Override protected double computePrefWidth(double height){return tabs.prefWidth(height);}
            @Override protected double computePrefHeight(double width){return tabs.prefHeight(width)+4;}
        };
        marker.prefWidthProperty().addListener((o,old,value)->tabWrap.requestLayout());
        tabs.widthProperty().addListener((o,old,value)->Platform.runLater(()->{if(tabIndicator==marker)updateTabIndicator(tabs,false);}));
        Platform.runLater(()->{if(tabIndicator==marker)updateTabIndicator(tabs,false);});
        ScrollPane tabStrip=new ScrollPane(tabWrap);tabStrip.setFitToHeight(true);tabStrip.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);tabStrip.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);tabStrip.setPannable(true);tabStrip.setPrefHeight(38);
        v.getProperties().put("search",search);v.getProperties().put("tabs",tabStrip);tabStrip.setVisible(!archive);tabStrip.setManaged(!archive);
        v.getChildren().addAll(search,tabStrip,navSlide);
        return v;
    }
    Node navigationRow(NavigationData.Entry entry){
        String id=entry.id();
        if(entry.kind()==NavigationData.Kind.CHAT)return chatRow(id);
        if(entry.kind()==NavigationData.Kind.ARCHIVE||entry.kind()==NavigationData.Kind.SAVED||entry.kind()==NavigationData.Kind.FEEDS){
            String key=entry.kind()==NavigationData.Kind.ARCHIVE?"archive":entry.kind()==NavigationData.Kind.SAVED?"bookmark":"layers";
            String text=entry.kind()==NavigationData.Kind.ARCHIVE?"Архив   "+w.chats("",true,"").size():entry.kind()==NavigationData.Kind.SAVED?"Избранное":"Ленты сообществ";
            Button b=cls(item(key,text,()->systemFolder(id)),"system-row");if(id.equals(current()))cls(b,"active");return b;
        }
        if(entry.kind()==NavigationData.Kind.FOLDER){
            Button b=item("folder",w.title(id),()->enterFolder(id));
            cls(b,"folder-row");drag(b,"folders",id);
            popup(b,act("Переименовать",()->rename(id)),act("Расформировать",()->{
                for(String c:w.list("chats"))if(id.equals(w.get("folder."+c)))w.set("folder."+c,"");
                w.remove("folders",id);
            }));return b;
        }
        if(entry.kind()==NavigationData.Kind.CATEGORY){
            Button b=item(w.flag("closed."+id)?"chevron_right":"chevron_down",w.title(id),()->{w.toggle("closed."+id);refreshSidebar();save();});
            cls(b,"folder-row");drag(b,"categories."+server,id);return b;
        }
        boolean audio=entry.kind()==NavigationData.Kind.VOICE_ROOM;
        int unread=w.list("unread."+id).size();
        Button b=item(audio?"volume_2":"hash",w.title(id)+(unread>0?"   · "+unread:""),()->{
            if(audio){call=w.title(id);draw();}else open(id);
        });
        if(id.equals(current()))cls(b,"active");if(unread>0)cls(b,"strong");
        popup(b,act("Настроить",()->panels.show(()->pages.room(server,id))),act("Переименовать",()->rename(id)));
        drag(b,"rooms."+server,id);return b;
    }
    HBox chatRow(String c){
        HBox h=new ChatRowView(avatar("avatar."+c,w.title(c),w.title(c),()->open(c)),NavigationData.row(w,c,tab),current().equals(c),w.flag("dense"));
        h.getChildren().get(0).setMouseTransparent(true);
        h.addEventFilter(MouseEvent.MOUSE_CLICKED,e->{if(e.getButton()==MouseButton.PRIMARY){open(c);e.consume();}});
        Menu folders=new Menu("Переместить в");folders.getItems().add(act("Без папки",()->w.set("folder."+c,"")));
        for(String f:w.list("folders"))folders.getItems().add(act(w.title(f),()->w.set("folder."+c,f)));
        Menu groups=new Menu("Вкладки");
        for(String g:w.list("tabs"))groups.getItems().add(act((w.list("group."+g).contains(c)?"✓ ":"")+w.title(g),()->w.d.membership(g,c)));
        popup(h,folders,groups,act(w.list("top."+tab).contains(c)?"Открепить чат":"Закрепить чат",()->w.flip("top."+tab,c)),act("Ярлык на панели",()->w.flip("short",c)),act("Переименовать",()->rename(c)),act(archive?"Восстановить":"В архив",()->w.toggle("arch."+c)));
        drag(h,"chats",c);return h;
    }
    boolean confirm(String title,String action){
        ButtonType yes=new ButtonType(action);
        Alert alert=new Alert(Alert.AlertType.CONFIRMATION,title,ButtonType.CANCEL,yes);
        alert.setTitle("Фотон");style(alert);
        return alert.showAndWait().orElse(ButtonType.CANCEL)==yes;
    }
    void copy(String value){
        ClipboardContent data=new ClipboardContent();data.putString(value);Clipboard.getSystemClipboard().setContent(data);
    }
    void find(){panels.search(current(),filter);}
    MenuItem action(String icon,String name,Runnable r){
        MenuItem m=act(name,r);m.setGraphic(symbol(icon,16));return m;
    }
    ContextMenu actions(String c,String i,boolean own){
        ContextMenu menu=new ContextMenu();
        var items=menu.getItems();
        items.add(emoji.strip(menu,i));
        if(!c.equals("saved")&&!w.d.feed(c))items.add(action("reply","Ответить",()->w.d.reply(c,i,"")));
        if(!w.flag("noCopy."+w.d.root(w.get("origin."+i))))items.add(action("copy","Копировать",()->copy(w.title(i))));
        items.add(action("bookmark",w.list("saved").contains(i)?"Убрать из избранного":"В избранное",()->w.d.mark(i,!w.list("saved").contains(i))));
        if(c.equals("saved")){
            Menu tags=new Menu("Метки");for(String k:w.list("tags"))tags.getItems().add(act((w.list("tags."+i).contains(k)?"✓ ":"")+w.title(k),()->w.flip("tags."+i,k)));
            tags.getItems().add(act("Новая метка",()->ask("Метка","",n->w.add("tags."+i,w.create("tags",n)))));
            items.add(tags);
        }else if(!w.d.feed(c))items.add(action("pin",w.pins(c).contains(i)?"Открепить":"Закрепить",()->w.pin(i)));
        if(!w.flag("noCopy."+w.d.root(w.get("origin."+i)))){MenuItem forward=new MenuItem("Переслать",symbol("forward",16));forward.setOnAction(e->forwardMessages(List.of(i)));items.add(forward);}
        if(w.d.writable(w.get("origin."+i)))items.add(action("hash","Обсудить",()->discuss(i)));
        items.add(action("ellipsis","Ещё",()->panels.show(()->pages.message(i))));
        items.add(action("circle_check","Выбрать",()->{selecting=true;selected.add(i);}));
        if(own&&!c.equals("saved")&&w.get("audio."+i).isEmpty()&&!w.flag("circle."+i))
            items.add(action("pencil","Редактировать",()->ask("Сообщение",w.title(i),x->w.d.edit(i,x))));
        if(!c.equals("saved")||w.get("origin."+i).equals("saved"))
            {MenuItem remove=new MenuItem("Удалить",symbol("trash",16));remove.setOnAction(e->deleteMessages(List.of(i)));items.add(clsMenu(remove));}
        if(w.flag("light"))menu.getStyleClass().add("light");
        return menu;
    }
    MenuItem clsMenu(MenuItem m){m.getStyleClass().add("danger");return m;}
    Node message(String c,String i){
        int pos=history.getItems().indexOf(i);
        String before=pos>0?history.getItems().get(pos-1):"";
        var presentation=MessagePresentation.row(w,c,i,before);
        boolean own=presentation.own(),flat=presentation.flat(),group=presentation.groupStart();
        VBox box=col();box.setSpacing(4);box.setMinWidth(0);box.setMaxWidth(flat?720:520);
        if(!flat){cls(box,"bubble");if(own)cls(box,"mine");if(!group)cls(box,"grouped");}
        else cls(box,"flat-message");
        if(w.d.feed(c)||c.equals("saved"))box.getChildren().add(cls(btn(w.d.path(w.get("origin."+i)),()->go(w.get("origin."+i),i)),"strong"));
        if(!w.get("forwarded."+i).isEmpty())box.getChildren().add(cls(dim("Переслано от "+w.get("forwarded."+i)),"signal"));
        if(!w.get("heading."+i).isEmpty())box.getChildren().add(title(w.get("heading."+i)));
        if(group&&(flat||(!own&&!w.get("type."+c).equals("Контакт"))))box.getChildren().add(cls(label(w.get("author."+i)),"signal"));
        String ref=w.get("reply."+i);
        if(!ref.isEmpty())box.getChildren().add(cls(btn(w.d.quote(i),()->{
            if(w.d.accessible(ref)){w.set("return."+c,i);draw();jump(ref);}}),"reply"));
        int n=0;
        for(String id:w.list("files."+i)){
            int index=n++;Button file=btn(w.title(id),()->attachments.gallery(i,index));
            if(Set.of("Фото","GIF","Стикеры").contains(w.value("kind."+id,Attachments.kind(w.title(id)))))file.setGraphic(attachments.thumb(id,144));
            file.setAccessibleText(w.title(id)+" "+w.get("alt."+i));file.setMaxWidth(310);box.getChildren().add(file);
        }
        Region t=emoji.text(w.title(i));t.setMaxWidth(flat?650:440);t.setMinWidth(0);
        Label meta=dim((w.list("saved").contains(i)?"★  ":"")+w.time(i,"HH:mm")+(w.flag("edited."+i)?" · изм.":""));
        meta.setMinWidth(Region.USE_PREF_SIZE);meta.setTooltip(new Tooltip(w.time(i,"dd.MM.yyyy HH:mm")));
        HBox line=row(t,meta);line.setAlignment(Pos.BOTTOM_LEFT);HBox.setHgrow(t,Priority.ALWAYS);
        if(!w.get("audio."+i).isEmpty())line.getChildren().add(0,icon("play","Воспроизвести / остановить",()->Voice.play(this,w.get("audio."+i))));
        if(!w.get("video."+i).isEmpty())line.getChildren().add(0,icon("video","Смотреть кружок",()->Player.open(this,w.get("video."+i),true)));
        if(w.title(i).length()>52){line.getChildren().remove(meta);HBox foot=row(gap(),meta);box.getChildren().addAll(line,foot);}else box.getChildren().add(line);
        String series=w.get("series."+i),signature=w.get("signature."+i);
        if(!signature.isEmpty())box.getChildren().add(dim(signature));
        if(!series.isEmpty())box.getChildren().add(btn("Серия · "+series,()->panels.show(()->pages.series(w.get("origin."+i),series))));
        String contact=w.get("contact."+i);
        if(!contact.isEmpty()&&w.d.visible(contact))box.getChildren().add(item("user_round","Контакт",()->panels.show(()->pages.contact(contact))));
        for(String choice:w.list("options."+i)){
            boolean voted=choice.equals(w.get("vote."+i));
            Button option=btn((voted?"✓   ":"○   ")+w.title(choice),()->panels.guard(()->{Poll.vote(w,i,choice);save();history.refresh();}));
            option.setDisable(w.flag("pollClosed."+i));option.setWrapText(true);option.setMaxWidth(320);box.getChildren().add(option);
        }
        String thread=w.get("thread."+i);
        if(!thread.isEmpty()||w.get("type."+w.get("origin."+i)).equals("Канал"))
            box.getChildren().add(btn("Обсуждение   "+w.list("history."+thread).size()+"   "+w.time(w.last(thread),"HH:mm"),()->panels.guard(()->discuss(i))));
        if(c.equals("saved")&&!w.get("note."+i).isEmpty())box.getChildren().add(dim(w.get("note."+i)));
        if(!w.reactions(i).isEmpty())box.getChildren().add(emoji.reactions(i));
        if(c.equals("saved"))for(String k:w.list("tags."+i))box.getChildren().add(dim("#"+w.title(k)));
        HBox content=row(box);
        if(!own&&flat&&group&&!c.equals("saved")&&!w.d.feed(c)){
            Label initials=cls(label(w.get("author."+i).isEmpty()?"?":w.get("author."+i).substring(0,1).toUpperCase(Locale.ROOT)),"message-avatar");
            content.getChildren().add(0,initials);
        }
        if(own&&!flat)content.setAlignment(Pos.CENTER_RIGHT);
        if(selecting){
            CheckBox tick=new CheckBox();tick.setSelected(selected.contains(i));
            tick.setOnAction(e->{if(tick.isSelected())selected.add(i);else selected.remove(i);});
            box.setOnMouseClicked(e->tick.fire());content.getChildren().add(0,tick);
        }else box.setOnContextMenuRequested(e->{actions(c,i,own).show(box,e.getScreenX(),e.getScreenY());e.consume();});
        return new MessageRowView(content,presentation,!firstUnread.isEmpty()&&firstUnread.equals(i));
    }
    ContextMenu chatMenu(String c){
        ContextMenu menu=new ContextMenu(
            new MenuItem("Поиск в переписке",symbol("search",16)),
            action("panel_left","Открыть в отдельном окне",()->detach(c)),
            action("settings","Управление и обсуждения",()->panels.show(()->pages.chat(c))),
            action("bell",w.flag("quiet."+c)?"Включить уведомления":"Отключить уведомления",()->w.toggle("quiet."+c)),
            action("circle_check","Выбрать сообщения",()->selecting=true),
            action("layers","Сменить фон чата",()->w.toggle("wall."+c)),
            action("copy","Копировать имя и адрес",()->copy(name(c)+" "+w.get("handle."+c))));
        menu.getItems().get(0).setOnAction(e->find());
        if(w.get("type."+c).equals("Контакт"))
            menu.getItems().add(act(w.flag("blocked."+c)?"Разблокировать":"Заблокировать",()->w.toggle("blocked."+c)));
        menu.getItems().addAll(new SeparatorMenuItem(),clsMenu(action("trash","Очистить историю",()->{
            if(confirm("Удалить историю и сохранённые ссылки на сообщения?","Очистить"))w.clearChat(c);
        })));
        if(w.list("chats").contains(c))menu.getItems().add(clsMenu(act("Удалить чат",()->{
            if(confirm("Удалить чат вместе с историей?","Удалить")){w.removeChat(c);open("");}
        })));
        return menu;
    }
    void details(String c){
        if(root.getRight()!=null&&Boolean.TRUE.equals(root.getRight().getProperties().get("profile"))){closeRight();return;}
        VBox v=cls(col(),"details");v.setPrefWidth(root.getWidth()<1050||hide?panelWidth:Math.min(panelWidth,root.getWidth()-740));v.setMinWidth(230);
        v.setSpacing(12);
        Button avatar=avatar("avatar."+c,name(c),"Переименовать",()->rename(c));avatar.setPrefSize(66,66);
        VBox who=col(avatar,title(name(c)));who.setAlignment(Pos.CENTER);
        if(!w.get("handle."+c).isEmpty())who.getChildren().add(dim(w.get("handle."+c)));
        else if(!server.isEmpty())who.getChildren().add(dim(w.title(server)));
        VBox content=col(who);
        Label bio=label(w.get("bio."+c));bio.setWrapText(true);
        if(!bio.getText().isBlank())content.getChildren().add(bio);
        if(w.get("type."+c).equals("Контакт")&&!w.flag("blocked."+c))
            content.getChildren().add(item("phone","Позвонить · макет",()->{call=name(c);draw();}));
        content.getChildren().addAll(option("Без уведомлений","quiet."+c),item("search","Поиск в переписке",this::find),new Separator());
        content.getChildren().add(item("settings","Управление и обсуждения",()->panels.show(()->pages.chat(c))));
        for(String section:new String[]{"Фото","Видео","Аудио","Файлы","Ссылки","Голосовые","Кружочки","Сохранено"}){
            List<String> ids=w.section(c,section);
            Button b=item(switch(section){case "Файлы","Ссылки"->"paperclip";case "Голосовые"->"mic";default->"video";},section+"   "+ids.size(),()->{});
            VBox entries=col();entries.setVisible(false);entries.setManaged(false);
            b.setDisable(ids.isEmpty());b.setOnAction(e->{entries.setVisible(!entries.isVisible());entries.setManaged(entries.isVisible());});
            for(String id:ids)entries.getChildren().add(btn(w.title(id),()->jump(id)));
            content.getChildren().addAll(b,entries);
        }
        v.getChildren().addAll(row(title("Информация"),gap(),icon("x","Закрыть",this::closeRight)),scroll(content));
        Region grip=new Region();grip.setPrefWidth(5);grip.setCursor(Cursor.H_RESIZE);
        grip.setOnMouseDragged(e->{panelWidth=Math.max(230,Math.min(root.getWidth()-root.getLeft().getBoundsInParent().getWidth()-380,root.getWidth()-e.getSceneX()));v.setPrefWidth(panelWidth);if(root.getRight() instanceof Region r){rightMotion.stop();r.setPrefWidth(panelWidth);}});
        grip.setOnMouseReleased(e->{w.set("panelWidth",""+(int)panelWidth);save();});HBox panel=row(grip,v);panel.setSpacing(0);
        HBox.setHgrow(v,Priority.ALWAYS);panel.getProperties().put("profile",true);openRight(panel,panelWidth);
    }
    void jump(String id){
        if(history==null)return;
        if(!history.getItems().contains(id)){filter="";draw();}
        if(!history.getItems().contains(id))return;
        history.scrollTo(id);history.getSelectionModel().select(id);
    }
    VBox conversation(){
        String c=current();
        if(c.isEmpty()){VBox empty=col(title("Выберите переписку"),dim("Откройте чат или создайте новый в списке сообщений."));empty.setAlignment(Pos.CENTER);return empty;}
        boolean saved=c.equals("saved"),feed=w.d.feed(c);
        HBox head=cls(row(icon("panel_left","Список переписок",()->{hide=navVisible;forced=!hide;layoutPanels();})),"top");
        if(saved||feed)head.getChildren().add(title(name(c)));
        else{
            Button user=cls(btn(name(c),()->details(c)),"identity");
            user.setMinWidth(0);user.setTooltip(new Tooltip(name(c)));head.getChildren().addAll(avatar("avatar."+c,name(c),"Информация",()->details(c)),user);
        }
        head.getChildren().add(gap());
        if(!saved&&!feed&&!w.flag("blocked."+c))head.getChildren().add(icon("phone","Звонок · макет",()->{call=name(c);draw();}));
        if(feed||saved)head.getChildren().add(menu("ellipsis","Действия",()->{
            MenuItem search=new MenuItem("Поиск",symbol("search",16));search.setOnAction(e->find());
            MenuItem options=new MenuItem(feed?"Источники":"Метки и экспорт");options.setOnAction(e->panels.show(feed?()->pages.feed(c):pages::saved));
            return new ContextMenu(search,options);
        }));else head.getChildren().add(menu("ellipsis","Действия с чатом",()->chatMenu(c)));
        VBox area=col(head);area.setMinWidth(0);
        if(w.flag("wall."+c))area.setStyle("-fx-background-color:linear-gradient(to bottom,-base,-own);");
        if(!w.d.parent(c).isEmpty())area.getChildren().add(btn("‹   "+w.d.path(w.d.parent(c)),()->go(w.d.parent(c),w.get("origin."+w.get("post."+c)).isEmpty()?"":w.get("post."+c))));
        if(w.get("type."+c).equals("Форум"))area.getChildren().add(btn("Темы форума",()->panels.show(()->pages.topics(c))));
        List<String> pins=w.pins(c);
        if(!pins.isEmpty()&&!w.flag("noPins."+c)){
            int idx=(int)(w.number("pinIndex."+c)%pins.size());String pin=pins.get(idx);
            Button text=btn(Discussions.excerpt(Markup.preview(w,w.title(pin))),()->jump(pin));text.setMinWidth(0);
            area.getChildren().add(row(icon("pin","Все закрепления",()->panels.show(()->pages.pins(c))),text,gap(),
                btn("‹",()->{w.set("pinIndex."+c,""+Math.floorMod(idx-1,pins.size()));change();}),dim((idx+1)+" / "+pins.size()),
                btn("›",()->{w.set("pinIndex."+c,""+(idx+1));change();}),icon("x","Скрыть",()->{w.toggle("noPins."+c);change();})));
        }
        if(selecting)area.getChildren().add(row(icon("x","Отмена",()->{selecting=false;selected.clear();draw();}),gap(),icon("forward","Переслать выбранные",()->forwardMessages(new ArrayList<>(selected))),icon("trash","Удалить выбранные",()->deleteMessages(new ArrayList<>(selected))),btn("Ещё",()->panels.show(()->pages.selection(new ArrayList<>(selected))))));
        if(!call.isEmpty())area.getChildren().add(row(gap(),dim("Макет звонка · "+call),icon("phone_off","Завершить",()->{call="";draw();})));
        if(!filter.isEmpty())area.getChildren().add(btn("   Поиск · "+filter+"   ×",()->{filter="";draw();}));
        if(saved){
            FlowPane tags=new FlowPane();tags.getChildren().add(btn("Все",()->{tag="";draw();}));
            for(String k:w.list("tags")){Button b=btn("#"+w.title(k),()->{tag=k;draw();});if(tag.equals(k))cls(b,"active");tags.getChildren().add(b);}
            area.getChildren().add(tags);
        }
        history=new ListView<>();history.getStyleClass().add("message-history");
        history.setCellFactory(l->new ListCell<>(){
            {setMinWidth(0);prefWidthProperty().bind(l.widthProperty().subtract(14));}
            protected void updateItem(String i,boolean empty){super.updateItem(i,empty);if(empty){setGraphic(null);return;}
                Region bubble=(Region)message(c,i);
                bubble.setMinWidth(0);bubble.setMaxWidth(Double.MAX_VALUE);bubble.prefWidthProperty().bind(widthProperty().subtract(8));
                setGraphic(bubble);}
        });
        history.setPlaceholder(dim("Здесь пока нет сообщений"));history.getItems().setAll(w.messages(c,filter,tag));
        if(!history.getItems().isEmpty()){
            String anchor=w.value("jump."+c,w.get("anchor."+c));w.set("jump."+c,"");
            if(history.getItems().contains(anchor))history.scrollTo(anchor);else history.scrollTo(history.getItems().size()-1);
        }
        ListView<String> local=history;
        local.addEventFilter(ScrollEvent.SCROLL,e->Platform.runLater(()->{
            if(local!=history||local.getScene()==null)return;
            local.lookupAll(".list-cell").stream().filter(n->n instanceof ListCell<?> cell&&!cell.isEmpty()&&n.getBoundsInParent().getMaxY()>0)
                .map(n->(ListCell<?>)n).min(Comparator.comparingInt(ListCell::getIndex)).ifPresent(cell->w.set("anchor."+c,cell.getItem().toString()));
        }));
        if(!w.get("return."+c).isEmpty())area.getChildren().add(btn("Вернуться",()->{String id=w.get("return."+c);w.set("return."+c,"");draw();jump(id);}));
        mountedHistory=history;
        latestButton=cls(icon("chevron_down","К последнему сообщению",()->{
            if(!history.getItems().isEmpty())history.scrollTo(history.getItems().size()-1);
            w.set("anchor."+c,"");save();
        }),"latest-button");
        historyPane=new StackPane(history,latestButton);StackPane.setAlignment(latestButton,Pos.BOTTOM_RIGHT);
        StackPane.setMargin(latestButton,new Insets(0,18,14,0));VBox.setVgrow(historyPane,Priority.ALWAYS);
        latestButton.setVisible(false);
        var listForButton=history;var down=latestButton;
        Platform.runLater(()->{
            if(mountedHistory!=listForButton)return;
            listForButton.applyCss();
            listForButton.lookupAll(".scroll-bar").stream().filter(n->n instanceof ScrollBar b&&b.getOrientation()==Orientation.VERTICAL)
                    .map(n->(ScrollBar)n).findFirst().ifPresent(b->{
                        Runnable update=()->down.setVisible(b.isVisible()&&b.getValue()<b.getMax()-.01);
                        b.valueProperty().addListener((o,old,value)->update.run());b.visibleProperty().addListener((o,old,value)->update.run());update.run();
                    });
        });
        area.getChildren().add(historyPane);

        if(w.flag("blocked."+c)){
            area.getChildren().add(btn("Разблокировать",()->{w.toggle("blocked."+c);change();}));
        }else if(w.d.writable(c)){
            mainReply=btn("   ×   Ответ   "+w.d.quote(c),()->{w.set("reply."+c,"");w.set("quote."+c,"");syncDraft(c);save();});
            mainReply.setManaged(w.d.accessible(w.get("reply."+c)));mainReply.setVisible(mainReply.isManaged());
            area.getChildren().add(mainReply);
            field=new TextArea(w.get("draft."+c));field.setPrefColumnCount(12);field.setPrefRowCount(1);field.setWrapText(true);field.setStyle("-fx-font-size:"+composerFont()+"px;");
            
            field.setPromptText(saved?"Добавить заметку":"Написать сообщение…");HBox.setHgrow(field,Priority.ALWAYS);
            field.textProperty().addListener((o,a,b)->{w.set("draft."+c,b);syncDraft(c);delay.playFromStart();});
            Runnable submit=()->{if(field.getText().isBlank())return;w.set("anchor."+c,"");String i=w.send(c,"Я",field.getText());w.set("silent."+i,w.get("silent."+c));if(saved)w.add("saved",i);boolean wasFiltered=!filter.isEmpty()||!tag.isEmpty();filter=tag="";if(wasFiltered){change();}else{field.clear();refreshConversation(true);if(history!=null){ListView<String> visibleHistory=history;Platform.runLater(()->{if(history!=visibleHistory)return;visibleHistory.applyCss();visibleHistory.layout();visibleHistory.lookupAll(".list-cell").stream().filter(n->n instanceof ListCell<?> cell&&i.equals(cell.getItem())).map(n->((ListCell<?>)n).getGraphic()).findFirst().ifPresent(n->FxMotion.sent(n,w));});}}if(field!=null)field.requestFocus();};
            field.addEventHandler(javafx.event.ActionEvent.ACTION,e->submit.run());
            field.addEventFilter(KeyEvent.KEY_PRESSED,e->{
                if(e.getCode()==KeyCode.ENTER&&!e.isShiftDown()&&w.flag("ctrlEnter")==e.isControlDown()){e.consume();submit.run();}
                else if(e.getCode()==KeyCode.V&&e.isShortcutDown()&&Clipboard.getSystemClipboard().hasImage()){
                    e.consume();attachments.paste(c,Clipboard.getSystemClipboard().getImage());
                }
            });
            area.setOnDragOver(e->{if(e.getDragboard().hasFiles())e.acceptTransferModes(TransferMode.COPY);});
            area.setOnDragDropped(e->{var files=new ArrayList<>(e.getDragboard().getFiles());e.setDropCompleted(true);Platform.runLater(()->attachments.preview(c,files,""));});
            Button attachment=menu("paperclip","Прикрепить",()->{
                MenuItem files=new MenuItem("Файлы, фото и видео"),other=new MenuItem("Опрос или контакт");
                files.setOnAction(e->attachments.choose(c,""));other.setOnAction(e->panels.show(()->pages.attachments(c)));
                return new ContextMenu(files,other);
            });
            Button smiles=icon("smile","Эмодзи, стикеры и GIF",this::toggleMedia);mediaToggle=smiles;
            mediaHost=cls(col(),"media-panel");mediaHost.setManaged(false);mediaHost.setVisible(false);
            VBox.setMargin(mediaHost,new Insets(0,12,0,12));area.getChildren().add(mediaHost);
            HBox compose=new ComposerView(smiles,field,attachment);
            voice=new Voice(this,c,compose);
            Voice control=voice;
            field.textProperty().addListener((o,a,b)->{if(a.isBlank()!=b.isBlank())control.update();});
            compose.getChildren().add(voice.control());
            area.getChildren().add(compose);
        }
        return area;
    }
    CheckBox option(String name,String key){
        CheckBox cb=new CheckBox(name);cb.setSelected(w.flag(key));cb.setOnAction(e->{w.toggle(key);change();});cb.setPadding(new Insets(7));return cb;
    }
    int composerFont(){long size=w.number("composerFont");return size==0?17:(int)Math.max(14,Math.min(22,size));}
    private final Set<String> advancedSettings=new HashSet<>();
    private String settingsCategory="Внешний вид";
    private Node emojiSettings(){
        ComboBox<EmojiAppearance> packs=new ComboBox<>();packs.getItems().setAll(EmojiAppearance.values());packs.setValue(EmojiAppearance.selected(w));
        packs.setOnAction(e->{packs.getValue().select(w);change();});
        HBox preview=row();for(String key:List.of("😀","🥰","🤔","🔥","🚀","🎉"))preview.getChildren().add(emoji.picture(key,30));
        return cls(col(title("Эмодзи"),row(label("Оформление"),gap(),packs),preview,dim("Системные зависят от ОС. Если шрифта нет, используется Noto. Noto Emoji · Apache/OFL; Twemoji · CC BY 4.0."),btn("Лицензии",()->info("Эмодзи","Noto Emoji — Google и участники, Apache 2.0 / OFL 1.1. Twemoji — Twitter, Inc. и участники; графика CC BY 4.0, изменён размер и создан атлас. Источники и лицензии включены в core.jar."))),"settings-card");
    }
    private Node fontSettings(){
        ComboBox<Integer> sizes=new ComboBox<>();sizes.getItems().setAll(14,15,16,17,18,19,20,21,22);sizes.setValue(composerFont());
        sizes.setOnAction(e->{w.set("composerFont",""+sizes.getValue());save();});
        return row(label("Размер текста ввода"),gap(),sizes,label("пкс"));
    }

    Node settings(){
        VBox v=col(row(icon("arrow_left","Назад",()->{page="";draw();}),title(page)));v.setPadding(new Insets(22));v.setSpacing(14);
        VBox sidebar=null;
        if(page.equals("Настройки")){
            sidebar=cls(col(title("Настройки")),"settings-sidebar");
            for(String category:List.of("Внешний вид","Анимации","Чаты","Уведомления","Конфиденциальность","Запись","Аккаунты","Дополнительно")){
                Button b=item(switch(category){case "Внешний вид"->"smile";case "Чаты"->"messages_square";case "Запись"->"mic";case "Аккаунты"->"user_round";default->"settings";},category,()->{settingsCategory=category;draw();});
                if(settingsCategory.equals(category))cls(b,"active");sidebar.getChildren().add(b);
            }
            sidebar.setPrefWidth(225);sidebar.setMinWidth(215);sidebar.setPadding(new Insets(16));
            v.getChildren().setAll(row(icon("arrow_left","Назад",()->{page="";draw();}),title(settingsCategory)));
        }
        if(page.equals("Профиль")){
            v.getChildren().add(item("user_round","Оформление, видимость и QR",()->panels.show(pages::profile)));
            for(String[] pair:new String[][]{{"name","Имя"},{"surname","Фамилия"},{"nickname","Ник"},{"status","Статус"},{"bio","О себе"}}){
                TextField t=new TextField(w.get(pair[0]));t.textProperty().addListener((o,a,b)->{w.set(pair[0],b);delay.playFromStart();});v.getChildren().add(col(dim(pair[1]),t));
            }
            v.getChildren().add(item("users","Сменить аккаунт",()->{page="Настройки";draw();}));
        }else if(page.equals("Источники")){
            for(String c:w.list("chats"))if(w.get("type."+c).equals("Канал"))v.getChildren().add(option("Скрыть · "+w.title(c),"exclude."+c));
        }else if(page.equals("Сервер")){
            v.getChildren().add(item("settings","Категории, комнаты, участники и события",()->panels.show(()->pages.community(server))));v.getChildren().addAll(item("pencil","Переименовать сервер",()->rename(server)),option("Модерация новых участников","moderate."+server),option("Отключить уведомления","quiet."+server),dim("Локальные роли"));
            for(String r:w.list("roles."+server))v.getChildren().add(option(w.title(r)+" · разрешить публикации","publish."+r));
            v.getChildren().add(item("plus","Добавить роль",()->ask("Роль","",n->w.create("roles."+server,n))));
        }else{
            switch(settingsCategory){
                case "Внешний вид" -> {
                    v.getChildren().addAll(cls(col(title("Интерфейс"),option("Светлая тема","light"),option("Крупный шрифт","large"),fontSettings()),"settings-card"),emojiSettings());
                    Button more=btn(advancedSettings.contains(settingsCategory)?"Скрыть расширенные настройки":"Расширенные настройки",()->{if(!advancedSettings.add(settingsCategory))advancedSettings.remove(settingsCategory);draw();});
                    v.getChildren().add(more);if(advancedSettings.contains(settingsCategory))v.getChildren().addAll(option("Иконки Phosphor вместо Lucide","phosphor"),option("Плотный список чатов","dense"),option("Сообщения без пузырей","flat"));
                }
                case "Уведомления" -> v.getChildren().add(item("messages_square","Уведомления по чатам",()->panels.show(()->pages.inbox(""))));
                case "Конфиденциальность" -> v.getChildren().add(item("user_round","Видимость профиля и QR",()->panels.show(pages::profile)));
                case "Анимации" -> {
                    v.getChildren().add(option("Отключить все анимации","noAnimations"));
                    ComboBox<String> speed=new ComboBox<>();speed.getItems().addAll("Быстрые","Обычные","Плавные");speed.setValue(w.value("animationSpeed","Обычные"));speed.setOnAction(e->{w.set("animationSpeed",speed.getValue());save();FxMotion.enter(speed,w,"navigation",180,0,4);});
                    v.getChildren().addAll(row(label("Скорость"),speed),title("Отдельные эффекты"));
                    for(String[] pair:new String[][]{{"navigation","Переходы между экранами"},{"title","Смена заголовка"},{"folders","Папки"},{"menus","Меню"},{"media","Медиапанель"},{"composer","Кнопка отправки"},{"messages","Новые сообщения"},{"panels","Боковые панели"}})
                        v.getChildren().add(option("Отключить · "+pair[1],"noAnimation."+pair[0]));
                }
                case "Чаты" -> {
                    for(String key:new String[]{"railMode","navMode"}){
                        ComboBox<String> mode=new ComboBox<>();mode.getItems().addAll("Всегда","Компактно","Авто");mode.setValue(w.value(key,"Всегда"));mode.setOnAction(e->{w.set(key,mode.getValue());change();});
                        v.getChildren().add(row(label(key.equals("railMode")?"Панель разделов":"Список чатов"),mode));
                    }
                    ComboBox<String> position=new ComboBox<>();position.getItems().addAll("Сверху","Снизу");position.setValue(w.value("archivePosition","Сверху"));position.setOnAction(e->{w.set("archivePosition",position.getValue());change();});
                    v.getChildren().addAll(row(label("Архив"),position),option("Отправлять стикеры без подтверждения","instant.Стикеры"),option("Отправлять GIF без подтверждения","instant.GIF"),item("layers","Папки и вкладки",()->panels.show(pages::home)));
                }
                case "Запись" -> {
                    ComboBox<String> source=new ComboBox<>();source.getItems().add("Системный микрофон");
                    for(var mixer:javax.sound.sampled.AudioSystem.getMixerInfo())if(javax.sound.sampled.AudioSystem.getMixer(mixer).getTargetLineInfo().length>0)source.getItems().add(mixer.getName());
                    source.setValue(w.value("voiceDevice","Системный микрофон"));source.setOnAction(e->{w.set("voiceDevice",source.getValue());save();});
                    v.getChildren().addAll(source,dim("Для кружков нужен FFmpeg в PATH"),option("Видео без звука","silentVideo"));
                    for(String key:new String[]{"cameraDevice","movieMic"}){
                        TextField device=new TextField(w.get(key));device.setPromptText(key.equals("cameraDevice")?"Камера · имя DirectShow, индекс macOS или /dev/video0":"Микрофон для видео · имя или индекс");
                        device.textProperty().addListener((o,old,value)->{w.set(key,value);delay.playFromStart();});v.getChildren().add(device);
                    }
                }
                case "Аккаунты" -> {
                    v.getChildren().add(item("user_round","Профиль · "+w.get("name"),()->{page="Профиль";draw();}));
                    for(String a:w.accounts())v.getChildren().add(item("users",w.accountName(a),()->{w.switchTo(a);resetAccount();}));
                    v.getChildren().add(item("plus","Новый локальный аккаунт",()->ask("Имя","",n->{w.newAccount(n);resetAccount();})));
                }
                default -> v.getChildren().addAll(item("menu","Все действия Фотона",()->panels.show(pages::home)),item("server","Сетевой режим · тестовый сервис",panels.live::start),dim("Фотон · Локальные данные этого устройства"));
            }
        }
        if(sidebar!=null){HBox area=new HBox(sidebar,scroll(v));HBox.setHgrow(area.getChildren().get(1),Priority.ALWAYS);return area;}
        return scroll(v);
    }
    void test(){
        try{
            w.set("noAnimations","1");
            int n=0;
            for(String screen:new String[]{"chat","profile","server","saved","settings","light","record","discussion","studio"}){
                if(screen.equals("discussion")){
                    w.toggle("light");home();
                    String post=w.d.posts("feed").get(0);String channel=w.get("origin."+post);
                    go(channel,post);field.setText("Черновик поста");
                    String topic=w.d.thread(post),first=w.send(topic,"Александр","Когда будет следующий выпуск?");
                    discuss(post);
                    ConversationPane pane=(ConversationPane)root.getRight();
                    w.d.reply(topic,first,"");pane.input.setText("Планируем в пятницу");pane.send();
                    if(!current().equals(channel)||!field.getText().equals("Черновик поста")||!first.equals(w.get("reply."+w.last(topic))))throw new AssertionError("Wrong reply target");
                    detach(channel);var other=windows.get(channel);
                    other.input.setText("Проверка двух окон");
                    if(!field.getText().equals(other.input.getText()))throw new AssertionError("Draft desynchronized");
                    other.close();
                    if(!windows.isEmpty())throw new AssertionError("Window leak");
                }
                if(screen.equals("studio")){
                    String id=pages.ed.draft(current(),"Выпуск 2","Тест **разметки**");
                    panels.show(()->pages.draft(id));
                }
                if(screen.equals("profile")){w.toggle("phosphor");draw();details(current());}
                if(screen.equals("record")){w.toggle("videoMode");draw();}
                if(screen.equals("server"))enter(w.list("servers").get(0));
                if(screen.equals("saved")){home();open("saved");}
                if(screen.equals("settings")){page="Настройки";draw();}
                if(screen.equals("light")){w.toggle("light");home();}
                root.applyCss();root.layout();
                ImageIO.write(SwingFXUtils.fromFXImage(sceneRoot.snapshot(null,null),null),"png",new File("build/"+screen+".png"));
                if(screen.equals("chat")){
                    if(navTitle==null||!navTitle.getText().equals("Фотон"))throw new AssertionError("Navigation title");
                    toggleArchive();if(!navTitle.getText().equals("Архив"))throw new AssertionError("Archive title");toggleArchive();
                    var slot=voice.control();var stable=List.copyOf(slot.getChildren());
                    field.setText("а");field.appendText("б");field.clear();
                    if(!stable.equals(slot.getChildren()))throw new AssertionError("Composer action replaced");
                    for(String type:List.of("Эмодзи","Стикеры","GIF")){showMedia(type);if(!mediaHost.isVisible())throw new AssertionError("Media selector");}
                    toggleMedia();if(mediaHost.isVisible())throw new AssertionError("Media toggle");
                    String msg=w.last(current());
                    EmojiAppearance.TWEMOJI.select(w);emoji.pick(msg);
                    sceneRoot.applyCss();sceneRoot.layout();
                    if(overlay.getChildren().isEmpty())throw new AssertionError("Reaction overlay did not open");
                    ImageIO.write(SwingFXUtils.fromFXImage(sceneRoot.snapshot(null,null),null),"png",new File("build/reactions.png"));
                    closeReaction();EmojiAppearance.SYSTEM.select(w);
                    String testFolder=w.create("folders","Проверка");String chat=current();
                    NavigationData.moveToFolder(w,chat,testFolder);enterFolder(testFolder);
                    if(!navTitle.getText().equals("Проверка")||navList.getItems().stream().noneMatch(entry->entry.id().equals(chat)))throw new AssertionError("Folder view");
                    toggleArchive();NavigationData.moveToFolder(w,chat,"");w.remove("folders",testFolder);refreshSidebar();
                    if(composerFont()!=17)throw new AssertionError("Default input font");
                    hide=true;layoutPanels();if(navSlot.getPrefWidth()!=0)throw new AssertionError("Collapsed width");hide=false;layoutPanels();
                    ContextMenu menu=actions(current(),msg,false);
                    menu.show(history,Side.TOP,0,0);
                    Parent holder=menu.getScene().getRoot();
                    holder.applyCss();holder.layout();
                    ImageIO.write(SwingFXUtils.fromFXImage(holder.snapshot(null,null),null),"png",new File("build/menu.png"));
                    HBox strip=(HBox)((CustomMenuItem)menu.getItems().get(0)).getContent();
                    ((Button)strip.getChildren().get(0)).fire();
                    if(!w.actors(msg,w.quick().get(0)).contains("Я"))throw new AssertionError("Reaction missing");
                    emoji.toggle(msg,w.quick().get(0));
                }
                n++;
            }
            voice.discard();home();
            String c=current();TextArea stable=field;ListView<String> stableHistory=history;field.setText("Проверка");field.fireEvent(new javafx.event.ActionEvent());
            if(stable!=field||stableHistory!=history)throw new AssertionError("Send rebuilt conversation");
            if(!w.title(w.last(c)).equals("Проверка"))throw new AssertionError();
            db.write(w.snapshot());if(!new Workspace(db.read()).last(c).equals(w.last(c)))throw new AssertionError();
            System.out.println("PHOTON_SMOKE_OK "+n);Platform.exit();
        }catch(Throwable t){t.printStackTrace();System.exit(1);}
    }
}
