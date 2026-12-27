import java.sql.*;
import java.util.*;
import java.nio.file.*;
import com.google.gson.*;

// 每个请求独占连接。读快照使用可重复读，写请求先锁定父任务。
final class Store implements AutoCloseable {
    static final String URL="jdbc:mysql://127.0.0.1:"+System.getenv("DB_PORT")+
        "/course6134?sslMode=DISABLED&allowPublicKeyRetrieval=true&connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&connectTimeout=3000&socketTimeout=15000";
    private final Connection c;
    Store() throws SQLException {
        c=DriverManager.getConnection(URL,"course6134",System.getenv("DB_PASS"));
        c.setTransactionIsolation(Connection.TRANSACTION_REPEATABLE_READ);
        c.setAutoCommit(false);
    }
    void commit() throws SQLException { c.commit(); }
    public void close() throws SQLException { try {c.rollback();} finally {c.close();} }
    void schema() throws Exception {
        try(var s=c.createStatement()){
            for(String sql:Files.readString(Path.of("schema.sql")).split(";"))
                if(!sql.isBlank()) s.execute(sql);
            // 显式演示模式只在空库导入示例，不修改已有内容。
            if("1".equals(System.getenv("DEMO")) && list("SELECT id FROM work LIMIT 1").isEmpty()){
                for(String sql:Files.readString(Path.of("seed.sql")).split(";"))
                    if(!sql.isBlank())s.execute(sql);
                commit();
            }
            System.out.println("JDBC: "+c.getMetaData().getDatabaseProductVersion()+" / "+c.getMetaData().getDriverVersion());
        }
    }
    // 只绑定数据参数。表名来自固定映射。
    private PreparedStatement statement(String sql,Object... args) throws SQLException {
        var s=c.prepareStatement(sql);
        for(int i=0;i<args.length;i++) s.setObject(i+1,args[i]);
        return s;
    }
    int update(String sql,Object... args) throws SQLException {
        try(var s=statement(sql,args)){return s.executeUpdate();}
    }
    JsonArray list(String sql,Object... args) throws SQLException {
        JsonArray rows=new JsonArray();
        try(var s=statement(sql,args);var r=s.executeQuery()){
            var meta=r.getMetaData();
            while(r.next()){
                JsonObject row=new JsonObject();
                for(int i=1;i<=meta.getColumnCount();i++){
                    String key=meta.getColumnLabel(i);
                    if(meta.getColumnType(i)==Types.INTEGER) row.addProperty(key,r.getInt(i));
                    else row.addProperty(key,r.getString(i));
                }
                rows.add(row);
            }
        }
        return rows;
    }
    boolean has(String sql,int id) throws SQLException {return !list(sql,id).isEmpty();}
    int inserted() throws SQLException {return list("SELECT LAST_INSERT_ID() AS n").get(0).getAsJsonObject().get("n").getAsInt();}
    record Task(int id,int revision,String title,String owner,int done,String evidence){}
    Task task(int id,boolean lock) throws SQLException {
        var rows=list("SELECT * FROM work WHERE id=?"+(lock?" FOR UPDATE":""),id);
        if(rows.isEmpty())throw new Problem(404,"未找到任务");
        return new Gson().fromJson(rows.get(0),Task.class);
    }
    JsonObject snapshot() throws SQLException {
        JsonObject obj=new JsonObject();
        for(String t:List.of("work","issue","history","plan","criterion","scenario","decision")){
            String key=t.equals("work")?"tasks":t.equals("issue")?"issues":t;
            String order=t.equals("plan")||t.equals("decision")?"work_id":"id";
            obj.add(key,list("SELECT * FROM "+t+" ORDER BY "+order+" DESC"));
        }
        obj.addProperty("ai",Advisor.mode());
        return obj;
    }
}
class Problem extends RuntimeException {
    final int code;
    Problem(int code,String text){super(text);this.code=code;}
}
