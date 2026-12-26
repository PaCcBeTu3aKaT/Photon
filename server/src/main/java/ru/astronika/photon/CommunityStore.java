package ru.astronika.photon;

import java.nio.file.Path;
import java.sql.*;
import java.util.*;
import static ru.astronika.photon.Policy.Right.*;

/** One serialized transaction per command, including the authorization decision. */
final class CommunityStore implements AutoCloseable {
    static final class Reject extends RuntimeException {
        final int status;
        Reject(int status){this.status=status;}
    }
    private final Connection db;
    CommunityStore(Path file)throws SQLException{
        db=DriverManager.getConnection("jdbc:sqlite:"+file.toAbsolutePath());
        try(var sql=db.createStatement()){
            sql.execute("PRAGMA journal_mode=WAL");
            sql.execute("PRAGMA busy_timeout=5000");
            sql.execute("CREATE TABLE IF NOT EXISTS spaces(id TEXT PRIMARY KEY, title TEXT NOT NULL, owner TEXT NOT NULL, slow INTEGER DEFAULT 0, approval INTEGER DEFAULT 0, history INTEGER DEFAULT 1)");
            sql.execute("CREATE TABLE IF NOT EXISTS members(space TEXT, actor TEXT, state TEXT, joined INTEGER, muted INTEGER DEFAULT 0, PRIMARY KEY(space,actor))");
            sql.execute("CREATE TABLE IF NOT EXISTS rooms(space TEXT, id TEXT, title TEXT, category TEXT, kind TEXT, locked INTEGER DEFAULT 0, PRIMARY KEY(space,id))");
            sql.execute("CREATE TABLE IF NOT EXISTS roles(space TEXT, id TEXT, title TEXT, rank INTEGER, PRIMARY KEY(space,id))");
            sql.execute("CREATE TABLE IF NOT EXISTS roleColors(space TEXT, role TEXT, color TEXT, PRIMARY KEY(space,role))");
            sql.execute("CREATE TABLE IF NOT EXISTS assignments(space TEXT, actor TEXT, role TEXT, PRIMARY KEY(space,actor,role))");
            sql.execute("CREATE TABLE IF NOT EXISTS rules(space TEXT, scope TEXT, subject TEXT, capability TEXT, decision TEXT, PRIMARY KEY(space,scope,subject,capability))");
            sql.execute("CREATE TABLE IF NOT EXISTS invites(id TEXT PRIMARY KEY, space TEXT, expires INTEGER, uses INTEGER, maker TEXT)");
            sql.execute("CREATE TABLE IF NOT EXISTS messages(seq INTEGER PRIMARY KEY AUTOINCREMENT, space TEXT, room TEXT, actor TEXT, nonce TEXT, time INTEGER, body TEXT, normalized TEXT, reply INTEGER, thread INTEGER, edited INTEGER DEFAULT 0, removed INTEGER DEFAULT 0, UNIQUE(space,actor,nonce))");
            sql.execute("CREATE INDEX IF NOT EXISTS stream ON messages(space,room,thread,seq)");
            sql.execute("CREATE TABLE IF NOT EXISTS votes(msg INTEGER,actor TEXT,emoji TEXT,PRIMARY KEY(msg,actor,emoji))");
            sql.execute("CREATE TABLE IF NOT EXISTS pins(msg INTEGER PRIMARY KEY, time INTEGER)");
            sql.execute("CREATE TABLE IF NOT EXISTS audit(seq INTEGER PRIMARY KEY AUTOINCREMENT,space TEXT,actor TEXT,command TEXT,target TEXT,time INTEGER)");
            sql.execute("CREATE TABLE IF NOT EXISTS appeals(space TEXT, actor TEXT, reason TEXT,PRIMARY KEY(space,actor))");
            sql.execute("""
                CREATE TABLE IF NOT EXISTS posts(
                    id TEXT PRIMARY KEY, space TEXT, room TEXT, author TEXT, body TEXT, state TEXT,
                    created INTEGER, reviewer TEXT DEFAULT '', editor TEXT DEFAULT '', note TEXT DEFAULT '',
                    due INTEGER DEFAULT 0, published INTEGER DEFAULT 0, version INTEGER DEFAULT 1)
                """);
            sql.execute("CREATE INDEX IF NOT EXISTS scheduled ON posts(state,due)");
            sql.execute("CREATE TABLE IF NOT EXISTS saved(actor TEXT,msg INTEGER, time INTEGER,PRIMARY KEY(actor,msg))");
        }
        db.setAutoCommit(false);
    }
    public synchronized void close()throws SQLException{db.close();}
    private PreparedStatement prepare(String sql,Object... values)throws SQLException{
        PreparedStatement st=db.prepareStatement(sql);
        for(int i=0;i<values.length;i++)st.setObject(i+1,values[i]);return st;
    }
    private int update(String sql,Object... args)throws SQLException{
        try(var st=prepare(sql,args)){return st.executeUpdate();}
    }
    private String value(String sql,Object... args)throws SQLException{
        try(var st=prepare(sql,args);var rs=st.executeQuery()){return rs.next()?Objects.toString(rs.getString(1),""):"";}
    }
    private long number(String sql,Object... args)throws SQLException{
        String raw=value(sql,args);return raw.isEmpty()?0:Long.parseLong(raw);
    }
    private void rows(Properties out,String sql,Object... args)throws SQLException{
        try(var st=prepare(sql,args);var rs=st.executeQuery()){
            var meta=rs.getMetaData();
            int count=0;
            while(rs.next()){
                for(int i=1;i<=meta.getColumnCount();i++)out.setProperty(count+"."+meta.getColumnLabel(i),Objects.toString(rs.getString(i),""));
                count++;
            }
            out.setProperty("count",""+count);
        }
    }
    private static String uuid(){return UUID.randomUUID().toString();}
    private static void require(boolean ok){if(!ok)throw new Reject(403);}
    private static void valid(boolean ok){if(!ok)throw new Reject(400);}
    private static String arg(Properties p,String key,int size){
        String v=p.getProperty(key,"").strip();valid(!v.isBlank()&&v.length()<=size&&v.indexOf(0)<0);return v;
    }
    private static int quantity(Properties p,String key,int def,int max){
        int n=Integer.parseInt(p.getProperty(key,""+def));valid(n>=0&&n<=max);return n;
    }
    synchronized Properties execute(String user,Properties request)throws SQLException{
        try{
            Properties response=new Command(user,request).run();db.commit();return response;
        }catch(SQLException|RuntimeException ex){db.rollback();throw ex;}
    }
    /** Recheck the publishing account and the reviewer inside the write transaction.
     * Each post commits separately. A failed authorization returns the post for review. */
    synchronized void publishDue(long now)throws SQLException{
        List<String[]> queue=new ArrayList<>();
        try(var st=prepare("SELECT id,space,room,editor,reviewer FROM posts WHERE state='scheduled' AND due<=? ORDER BY due,id LIMIT 50",now);var rs=st.executeQuery()){
            while(rs.next())queue.add(new String[]{rs.getString(1),rs.getString(2),rs.getString(3),rs.getString(4),rs.getString(5)});
        }finally{db.commit();}
        for(String[] entry:queue){
            Properties p=new Properties();
            p.setProperty("command","publishDue");p.setProperty("space",entry[1]);p.setProperty("room",entry[2]);
            try{
                Command editor=new Command(entry[3],p),reviewer=new Command(entry[4],p);
                editor.checkEditor(PUBLISH);reviewer.checkEditor(REVIEW);
                String body=value("SELECT body FROM posts WHERE id=? AND state='scheduled'",entry[0]);
                require(!body.isEmpty());
                editor.publishPost(entry[0],body,now);
                db.commit();
            }catch(Reject denied){
                db.rollback();
                update("UPDATE posts SET state='review',version=version+1,due=0,reviewer='',editor='' WHERE id=? AND state='scheduled'",entry[0]);
                update("INSERT INTO audit(space,actor,command,target,time) VALUES(?,?,?,?,?)",entry[1],entry[3],"postDeferred",entry[0],now);
                db.commit();
            }catch(SQLException|RuntimeException ex){db.rollback();throw ex;}
        }
    }
    private final class Command {
        final String actor,cmd,space,room,target;
        final Properties p,out=new Properties();
        final long now=System.currentTimeMillis();
        boolean owner;
        long since;
        Command(String user,Properties request){
            actor=user;p=request;cmd=arg(p,"command",32);space=p.getProperty("space","");
            room=p.getProperty("room","main");target=p.getProperty("target","");
            valid(target.length()<=64&&space.length()<=48&&room.length()<=48);
        }
        void audit(String id,String detail)throws SQLException{
            update("INSERT INTO audit(space,actor,command,target,time) VALUES(?,?,?,?,?)",id,actor,cmd,detail,now);
        }
        boolean allowed(String roomId,Policy.Right right)throws SQLException{
            return owner||effective(actor,roomId,right);
        }
        boolean effective(String user,String roomId,Policy.Right right)throws SQLException{
            String category=value("SELECT category FROM rooms WHERE space=? AND id=?",space,roomId);
            List<Policy.Rule> rules=new ArrayList<>();
            try(var st=prepare("""
                SELECT decision FROM rules WHERE space=? AND capability=? AND scope IN ('*',?,?)
                AND (subject IN ('*',?) OR subject IN (SELECT role FROM assignments WHERE space=? AND actor=?))
                """,space,right.name(),roomId,category,user,space,user);var rs=st.executeQuery()){
                while(rs.next())rules.add(Policy.Rule.valueOf(rs.getString(1)));
            }
            return Policy.allowed(right.basic,rules);
        }
        long rank(String user)throws SQLException{
            return number("SELECT max(rank) FROM roles r JOIN assignments a ON a.space=r.space AND a.role=r.id WHERE r.space=? AND a.actor=?",space,user);
        }
        void active(String user)throws SQLException{
            require(value("SELECT state FROM members WHERE space=? AND actor=?",space,user).equals("active"));
        }
        void moderate(String user)throws SQLException{
            require(!user.equals(actor)&&!user.equals(value("SELECT owner FROM spaces WHERE id=?",space)));
            require(owner||allowed("*",MODERATE)&&rank(user)<rank(actor));
        }
        void membership(String group,String user,String state)throws SQLException{
            update("INSERT OR REPLACE INTO members(space,actor,state,joined) VALUES(?,?,?,?)",group,user,state,now);
        }
        Properties join()throws SQLException{
            String token=arg(p,"invite",48);
            String s=value("SELECT space FROM invites WHERE id=? AND uses>0 AND expires>?",token,now);
            require(!s.isEmpty());
            String state=value("SELECT state FROM members WHERE space=? AND actor=?",s,actor);
            require(!state.equals("banned"));
            out.setProperty("title",value("SELECT title FROM spaces WHERE id=?",s));
            if(cmd.equals("preview"))return out;
            if(state.isEmpty()||state.equals("removed")){
                state=number("SELECT approval FROM spaces WHERE id=?",s)==1?"pending":"active";
                membership(s,actor,state);update("UPDATE invites SET uses=uses-1 WHERE id=?",token);audit(s,state);
            }
            out.setProperty("state",state);out.setProperty("space",s);return out;
        }
        Properties run()throws SQLException{
            if(cmd.equals("me")){out.setProperty("actor",actor);return out;}
            if(cmd.equals("blocked")){
                rows(out,"SELECT space,EXISTS(SELECT 1 FROM appeals a WHERE a.space=m.space AND a.actor=m.actor) AS appealed FROM members m WHERE actor=? AND state='banned'",actor);return out;
            }
            if(cmd.equals("spaces")){
                rows(out,"SELECT s.id,s.title FROM spaces s JOIN members m ON m.space=s.id WHERE actor=? AND state='active' ORDER BY title,id LIMIT 100",actor);return out;
            }
            if(cmd.equals("create")){
                String s=uuid();update("INSERT INTO spaces(id,title,owner) VALUES(?,?,?)",s,arg(p,"title",120),actor);
                membership(s,actor,"active");
                for(String[] r:new String[][]{{"main","Общий","text"},{"news","Объявления","channel"},{"forum","Предложения","forum"}})
                    update("INSERT INTO rooms(space,id,title,category,kind) VALUES(?,?,?,'default',?)",s,r[0],r[1],r[2]);
                audit(s,s);out.setProperty("space",s);return out;
            }
            if(cmd.equals("join")||cmd.equals("preview"))return join();
            if(cmd.equals("appeal")){
                require("banned".equals(value("SELECT state FROM members WHERE space=? AND actor=?",space,actor)));
                update("INSERT OR REPLACE INTO appeals VALUES(?,?,?)",space,actor,arg(p,"text",1000));audit(space,actor);return out;
            }
            active(actor);
            owner=actor.equals(value("SELECT owner FROM spaces WHERE id=?",space));
            since=number("SELECT joined FROM members WHERE space=? AND actor=? AND (SELECT history FROM spaces WHERE id=?)=0",space,actor,space);
            if(cmd.equals("rooms")){
                List<String> ids=new ArrayList<>();
                try(var st=prepare("SELECT id FROM rooms WHERE space=? ORDER BY rowid",space);var rs=st.executeQuery()){
                    while(rs.next())ids.add(rs.getString(1));
                }
                int index=0;
                for(String id:ids)if(allowed(id,READ)){
                    out.setProperty(index+".id",id);
                    try(var st=prepare("SELECT title,kind,category FROM rooms WHERE space=? AND id=?",space,id);var rs=st.executeQuery()){
                        if(rs.next())for(String key:List.of("title","kind","category"))out.setProperty(index+"."+key,rs.getString(key));
                    }
                    index++;
                }
                if(owner)for(String key:List.of("slow","history","approval"))out.setProperty(key,value("SELECT "+key+" FROM spaces WHERE id=?",space));
                out.setProperty("moderator",""+allowed("*",MODERATE));
                out.setProperty("invite",""+allowed("*",INVITE));out.setProperty("owner",""+owner);
                out.setProperty("count",""+index);return out;
            }
            switch(cmd){
                case "roles" -> {
                    require(owner);
                    if(!target.isEmpty())active(target);
                    rows(out,"""
                        SELECT r.id,r.title,r.rank,coalesce(c.color,'') AS color,
                          EXISTS(SELECT 1 FROM assignments a WHERE a.space=r.space AND a.role=r.id AND a.actor=?) AS assigned
                        FROM roles r LEFT JOIN roleColors c ON c.space=r.space AND c.role=r.id
                        WHERE r.space=? ORDER BY r.rank DESC,r.title,r.id LIMIT 50 OFFSET ?
                        """,target,space,quantity(p,"offset",0,100000));
                    return out;
                }
                case "permissions" -> {
                    require(owner);
                    String scope=arg(p,"scope",48),subject=arg(p,"subject",48);
                    validScope(scope,subject);
                    boolean individual=!subject.equals("*")&&!"".equals(value("SELECT actor FROM members WHERE space=? AND actor=? AND state='active'",space,subject));
                    boolean privileged=value("SELECT owner FROM spaces WHERE id=?",space).equals(subject);
                    for(Policy.Right right:Policy.Right.values()){
                        String rule=value("SELECT decision FROM rules WHERE space=? AND scope=? AND subject=? AND capability=?",space,scope,subject,right.name());
                        out.setProperty(right.name(),rule.isEmpty()?"INHERIT":rule);
                        if(individual)out.setProperty("effective."+right,""+(privileged||effective(subject,scope,right)));
                    }
                    return out;
                }
                case "invite" -> {
                    require(allowed("*",INVITE));
                    int uses=quantity(p,"uses",1,1000),ttl=quantity(p,"ttl",3600,604800);valid(ttl>0&&uses>0);
                    String token=uuid();update("INSERT INTO invites VALUES(?,?,?,?,?)",token,space,now+ttl*1000L,uses,actor);out.setProperty("invite",token);
                }
                case "revoke" -> {
                    require(allowed("*",INVITE));update("DELETE FROM invites WHERE space=? AND id=? AND (maker=? OR ?=1)",space,arg(p,"invite",48),actor,owner?1:0);
                }
                case "settings" -> {
                    require(owner);update("UPDATE spaces SET slow=?,approval=?,history=? WHERE id=?",quantity(p,"slow",0,86400),quantity(p,"approval",0,1),quantity(p,"history",1,1),space);
                }
                case "transfer" -> {
                    require(owner&&!actor.equals(target)&&target.equals(p.getProperty("confirm")));active(target);
                    update("UPDATE spaces SET owner=? WHERE id=?",target,space);
                }
                case "addRoom" -> {
                    require(owner);String id=uuid(),kind=arg(p,"kind",16);
                    valid(Set.of("text","forum","voice","channel","event").contains(kind));
                    String category=p.getProperty("category","default");valid(category.matches("[a-z0-9_]{1,32}"));
                    valid(value("SELECT id FROM rooms WHERE space=? AND id=?",space,category).isEmpty());
                    update("INSERT INTO rooms(space,id,title,category,kind) VALUES(?,?,?,?,?)",space,id,arg(p,"title",120),category,kind);out.setProperty("room",id);
                }
                case "members" -> {
                    out.setProperty("moderator",""+allowed("*",MODERATE));out.setProperty("owner",""+owner);
                    require(allowed("*",READ));
                    rows(out,"SELECT actor,state FROM members WHERE space=? AND (state='active' OR ?=1) AND actor LIKE ? ORDER BY actor LIMIT 50 OFFSET ?",
                        space,allowed("*",MODERATE)?1:0,"%"+p.getProperty("query","")+"%",quantity(p,"offset",0,10000000));return out;
                }
                case "audit","appeals" -> {
                    require(allowed("*",MODERATE));
                    if(cmd.equals("audit"))rows(out,"SELECT seq,actor,command,target,time FROM audit WHERE space=? ORDER BY seq DESC LIMIT 50",space);
                    else rows(out,"SELECT actor,reason FROM appeals WHERE space=? LIMIT 50",space);return out;
                }
                case "approve","ban","unban","remove","timeout" -> {
                    moderate(target);String state=value("SELECT state FROM members WHERE space=? AND actor=?",space,target);
                    require(!state.isEmpty());
                    if(cmd.equals("timeout")){
                        active(target);update("UPDATE members SET muted=? WHERE space=? AND actor=?",now+quantity(p,"seconds",60,604800)*1000L,space,target);
                    }else{
                        if(cmd.equals("approve"))require(state.equals("pending"));
                        if(cmd.equals("unban"))require(state.equals("banned"));
                        if(state.equals("banned"))require(cmd.equals("unban"));
                        membership(space,target,switch(cmd){case "approve"->"active";case "ban"->"banned";default->"removed";});
                        update("DELETE FROM assignments WHERE space=? AND actor=?",space,target);
                        update("DELETE FROM invites WHERE space=? AND maker=?",space,target);
                        if(cmd.equals("unban"))update("DELETE FROM appeals WHERE space=? AND actor=?",space,target);
                    }
                }
                case "role" -> {
                    require(owner);String id=uuid(),color=p.getProperty("color","#889B91");
                    valid(color.matches("#[0-9A-Fa-f]{6}"));
                    update("INSERT INTO roles VALUES(?,?,?,?)",space,id,arg(p,"title",64),quantity(p,"rank",1,10000));
                    update("INSERT INTO roleColors VALUES(?,?,?)",space,id,color);out.setProperty("role",id);
                    audit(space,id);return out;
                }
                case "assign" -> {
                    active(target);require(allowed("*",ROLES)&&!actor.equals(target)&&!value("SELECT owner FROM spaces WHERE id=?",space).equals(target));
                    String role=arg(p,"role",48);
                    String level=value("SELECT rank FROM roles WHERE space=? AND id=?",space,role);require(!level.isEmpty());
                    // Only the owner can delegate an arbitrary set of permissions.
                    require(owner);
                    if(quantity(p,"add",1,1)==1)update("INSERT OR IGNORE INTO assignments VALUES(?,?,?)",space,target,role);
                    else update("DELETE FROM assignments WHERE space=? AND actor=? AND role=?",space,target,role);
                    audit(space,target+"/"+role+"/"+p.getProperty("add","1"));return out;
                }
                case "rule" -> {
                    require(owner);
                    String scope=arg(p,"scope",48),subject=arg(p,"subject",48);
                    validScope(scope,subject);
                    String right=Policy.Right.valueOf(arg(p,"right",20)).name(),rule=Policy.Rule.valueOf(arg(p,"decision",10)).name();
                    update("INSERT OR REPLACE INTO rules VALUES(?,?,?,?,?)",space,scope,subject,right,rule);
                    audit(space,scope+"/"+subject+"/"+right+"/"+rule);return out;
                }
                default -> {return stream();}
            }
            audit(space,target);return out;
        }
        void validScope(String scope,String subject)throws SQLException{
            valid(scope.equals("*")||!value("SELECT id FROM rooms WHERE space=? AND (id=? OR category=?)",space,scope,scope).isEmpty());
            valid(subject.equals("*")||!value("SELECT id FROM roles WHERE space=? AND id=?",space,subject).isEmpty()||!value("SELECT actor FROM members WHERE space=? AND actor=?",space,subject).isEmpty());
        }
        String author(long msg)throws SQLException{
            String who=value("SELECT actor FROM messages WHERE space=? AND room=? AND seq=? AND time>=? AND removed=0",space,room,msg,since);
            require(!who.isEmpty());return who;
        }
        void checkEditor(Policy.Right right)throws SQLException{
            active(actor);
            owner=actor.equals(value("SELECT owner FROM spaces WHERE id=?",space));
            require(allowed(room,READ)&&allowed(room,right)&&allowed(room,WRITE));
            require(number("SELECT muted FROM members WHERE space=? AND actor=?",space,actor)<=now);
            require(number("SELECT count(*) FROM rooms WHERE space=? AND id=? AND kind='channel' AND locked=0",space,room)==1);
        }
        void publishPost(String id,String body,long timestamp)throws SQLException{
            update("INSERT INTO messages(space,room,actor,nonce,time,body,normalized,reply,thread) VALUES(?,?,?,?,?,?,?,0,0)",
                space,room,actor,uuid(),timestamp,body,Search.norm(body));
            long seq=number("SELECT last_insert_rowid()");
            require(update("UPDATE posts SET state='published',published=?,version=version+1 WHERE id=? AND state='scheduled'",seq,id)==1);
            audit(space,id+"/"+seq);
        }
        Properties studio(boolean restricted,boolean locked)throws SQLException{
            boolean review=allowed(room,REVIEW),publish=allowed(room,PUBLISH);
            if(cmd.equals("studio")){
                out.setProperty("review",""+review);out.setProperty("publish",""+publish);
                out.setProperty("write",""+(!restricted&&!locked&&allowed(room,WRITE)));
                rows(out,"""
                    SELECT id,author,body,state,version,created,due,published,CASE WHEN ?=1 THEN note ELSE '' END AS note
                    FROM posts WHERE space=? AND room=? AND (author=? OR (?=1 AND state!='draft' AND created>=?))
                    ORDER BY CASE state WHEN 'published' THEN 2 WHEN 'rejected' THEN 1 ELSE 0 END, created DESC,id
                    LIMIT 25 OFFSET ?
                    """,review||publish?1:0,space,room,actor,review||publish?1:0,since,quantity(p,"offset",0,1000000));
                return out;
            }
            require(!restricted&&!locked&&allowed(room,WRITE));
            if(cmd.equals("postCreate")){
                String id=uuid();
                update("INSERT INTO posts(id,space,room,author,body,state,created) VALUES(?,?,?,?,?,'draft',?)",id,space,room,actor,arg(p,"text",6000),now);
                out.setProperty("post",id);audit(space,id);return out;
            }
            String id=arg(p,"post",48);
            String author=value("SELECT author FROM posts WHERE id=? AND space=? AND room=? AND (author=? OR created>=?)",id,space,room,actor,since);
            require(!author.isEmpty()&&(actor.equals(author)||review||publish));
            String state=value("SELECT state FROM posts WHERE id=?",id);
            boolean mine=actor.equals(author);
            require(!state.equals("draft")||mine);
            if(number("SELECT version FROM posts WHERE id=?",id)!=quantity(p,"version",0,Integer.MAX_VALUE))throw new Reject(409);
            switch(cmd){
                case "postEdit" -> {
                    require(mine&&(state.equals("draft")||state.equals("rejected")));
                    update("UPDATE posts SET body=?,state='draft',note='' WHERE id=?",arg(p,"text",6000),id);
                }
                case "postSubmit" -> {
                    require(mine&&state.equals("draft"));
                    update("UPDATE posts SET state='review' WHERE id=?",id);
                }
                case "postReview" -> {
                    require(review&&state.equals("review"));
                    boolean approve=quantity(p,"approve",0,1)==1;
                    String note=p.getProperty("note","");valid(note.length()<=1000);
                    update("UPDATE posts SET state=?,reviewer=?,note=? WHERE id=?",approve?"approved":"rejected",actor,note,id);
                }
                case "postSchedule" -> {
                    require(publish&&state.equals("approved"));
                    long due=Long.parseLong(p.getProperty("due","0"));valid(due>=0);
                    update("UPDATE posts SET state='scheduled',due=?,editor=? WHERE id=?",due==0?now:due,actor,id);
                }
                case "postReturn" -> {
                    require((mine||review||publish)&&Set.of("review","scheduled","approved").contains(state));
                    update("UPDATE posts SET state='draft',reviewer='',editor='',due=0 WHERE id=?",id);
                }
                default -> throw new Reject(400);
            }
            update("UPDATE posts SET version=version+1 WHERE id=?",id);audit(space,id);return out;
        }
        Properties stream()throws SQLException{
            String kind=value("SELECT kind FROM rooms WHERE space=? AND id=?",space,room);
            require(!kind.isEmpty()&&allowed(room,READ));
            long msg=Long.parseLong(p.getProperty("msg","0")),thread=Long.parseLong(p.getProperty("thread","0"));
            if(thread!=0)author(thread);
            boolean locked=number("SELECT locked FROM rooms WHERE space=? AND id=?",space,room)==1;
            boolean restricted=number("SELECT muted FROM members WHERE space=? AND actor=?",space,actor)>now;
            if(cmd.equals("studio")||cmd.startsWith("post")){
                require(kind.equals("channel"));return studio(restricted,locked);
            }
            boolean write=allowed(room,WRITE)&&(!kind.equals("channel")||thread>0||allowed(room,PUBLISH))
                &&(thread==0||allowed(room,THREAD))&&!restricted&&!locked;
            switch(cmd){
                case "history","find","saved","pins" -> {
                    String clause=switch(cmd){
                        case "saved" -> " AND saved.msg IS NOT NULL";
                        case "pins" -> " AND pins.msg IS NOT NULL";
                        case "find" -> "";
                        default -> " AND m.thread="+thread;
                    };
                    String query=cmd.equals("find")?Search.norm(arg(p,"query",160)):"";
                    long after=Long.parseLong(p.getProperty("after","0"));valid(after>=0);
                    rows(out,"""
                        SELECT m.seq,m.actor,m.time,m.body,m.reply,m.thread,m.edited,
                            pins.msg IS NOT NULL AS pinned,saved.msg IS NOT NULL AS saved,
                            (SELECT count(*) FROM messages r WHERE r.thread=m.seq AND r.space=m.space AND r.room=m.room AND r.removed=0 AND r.time>=?) AS replies,
                            (SELECT count(*) FROM votes v WHERE v.msg=m.seq) AS reactions
                        FROM messages m LEFT JOIN pins ON pins.msg=m.seq
                        LEFT JOIN saved ON saved.msg=m.seq AND saved.actor=?
                        WHERE m.space=? AND m.room=? AND m.seq>? AND m.time>=? AND m.removed=0
                        AND instr(m.normalized,?)>0
                        """+clause+" ORDER BY m.seq LIMIT 40",since,actor,space,room,after,since,query);
                    out.setProperty("pin",""+allowed(room,PIN));out.setProperty("moderator",""+allowed(room,MODERATE));
                    out.setProperty("kind",kind);
                    out.setProperty("locked",""+locked);
                    out.setProperty("writable",""+write);return out;
                }
                case "send" -> {
                    require(write);
                    String nonce=arg(p,"nonce",64),body=arg(p,"text",6000);
                    long reply=Long.parseLong(p.getProperty("reply","0"));
                    if(reply!=0){author(reply);require(number("SELECT thread FROM messages WHERE seq=?",reply)==thread||reply==thread);}
                    long prior=number("SELECT seq FROM messages WHERE space=? AND actor=? AND nonce=?",space,actor,nonce);
                    if(prior!=0){
                        if(number("SELECT count(*) FROM messages WHERE room=? AND seq=? AND body=? AND thread=? AND reply=? AND removed=0 AND time>=?",room,prior,body,thread,reply,since)==0)
                            throw new Reject(409);
                        out.setProperty("msg",""+prior);return out;
                    }
                    long slow=number("SELECT slow FROM spaces WHERE id=?",space);
                    if(!owner&&slow>0&&number("SELECT max(time) FROM messages WHERE space=? AND room=? AND actor=?",space,room,actor)>now-1000*slow)throw new Reject(429);
                    update("INSERT INTO messages(space,room,actor,nonce,time,body,normalized,reply,thread) VALUES(?,?,?,?,?,?,?,?,?)",space,room,actor,nonce,now,body,Search.norm(body),reply,thread);
                    out.setProperty("msg",value("SELECT last_insert_rowid()"));return out;
                }
                case "votes" -> {
                    author(msg);rows(out,"SELECT emoji,count(*) AS total,max(actor=?) AS mine FROM votes WHERE msg=? GROUP BY emoji ORDER BY min(rowid) LIMIT 100 OFFSET ?",actor,msg,quantity(p,"offset",0,100000));
                    return out;
                }
                case "react","pin","save" -> {
                    author(msg);boolean add=quantity(p,"add",1,1)==1;
                    if(cmd.equals("react")){
                        String emoji=arg(p,"emoji",64);valid(Emoji.index(emoji)>=0);
                        require(!add||!restricted&&allowed(room,REACT));
                        if(add)update("INSERT OR IGNORE INTO votes VALUES(?,?,?)",msg,actor,emoji);
                        else update("DELETE FROM votes WHERE msg=? AND actor=? AND emoji=?",msg,actor,emoji);
                        return out;
                    }
                    if(cmd.equals("save")){
                        if(add)update("INSERT OR IGNORE INTO saved VALUES(?,?,?)",actor,msg,now);
                        else update("DELETE FROM saved WHERE actor=? AND msg=?",actor,msg);
                        return out;
                    }
                    require(allowed(room,PIN));
                    if(add)update("INSERT OR IGNORE INTO pins VALUES(?,?)",msg,now);
                    else update("DELETE FROM pins WHERE msg=?",msg);
                }
                case "edit" -> {
                    require(write&&author(msg).equals(actor)&&number("SELECT thread FROM messages WHERE seq=?",msg)==thread);
                    String text=arg(p,"text",6000);
                    update("UPDATE messages SET body=?,normalized=?,edited=1 WHERE seq=?",text,Search.norm(text),msg);
                }
                case "delete" -> {
                    require(author(msg).equals(actor)||allowed(room,MODERATE));
                    update("UPDATE messages SET body='',normalized='',removed=1 WHERE seq=?",msg);
                    update("UPDATE posts SET body='',note='',state='withdrawn',version=version+1 WHERE published=?",msg);
                    for(String table:List.of("votes","pins","saved"))update("DELETE FROM "+table+" WHERE msg=?",msg);
                }
                case "lock" -> {
                    require(allowed(room,MODERATE));update("UPDATE rooms SET locked=? WHERE space=? AND id=?",quantity(p,"locked",1,1),space,room);
                }
                default -> throw new Reject(400);
            }
            audit(space,room+"/"+msg);return out;
        }
    }
}
