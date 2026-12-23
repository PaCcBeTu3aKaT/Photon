package ru.astronika.photon;

import java.nio.file.*;
import java.sql.*;

public final class Launch {
    public static void main(String[] args){javafx.application.Application.launch(Photon.class,args);}
}
final class Database implements Workspace.Store {
    final String url;
    Database(Path path)throws Exception{
        Files.createDirectories(path.getParent());
        url="jdbc:sqlite:"+path;
        try(Connection c=DriverManager.getConnection(url);Statement s=c.createStatement()){
            s.execute("CREATE TABLE IF NOT EXISTS local_state (id INTEGER PRIMARY KEY, payload BLOB NOT NULL)");
        }
    }
    public byte[] read() throws Exception{
        try(Connection c=DriverManager.getConnection(url);Statement s=c.createStatement();ResultSet r=s.executeQuery("SELECT payload FROM local_state WHERE id=1")){
            return r.next()?r.getBytes(1):null;
        }
    }
    public void write(byte[] state)throws Exception{
        try(Connection c=DriverManager.getConnection(url);PreparedStatement s=c.prepareStatement("INSERT OR REPLACE INTO local_state VALUES(1,?)")){
            s.setBytes(1,state);s.executeUpdate();
        }
    }
}
