import com.google.gson.*;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Set;

final class Workflow {
    private final Store db;
    private final JsonObject data;
    private int id;
    private final String role;
    Workflow(Store db,JsonObject data,String role){this.db=db;this.data=data;this.role=role;}
    String field(String k,int max){
        var value=data.get(k);
        if(!(value instanceof JsonPrimitive p && p.isString())||p.getAsString().isBlank())
            throw new Problem(400,"必须填写完整信息");
        String text=p.getAsString().strip();
        if(text.length()>max)throw new Problem(400,"输入过长");
        return text;
    }
    String text(String k){return field(k,250);}
    int number(String k){
        var x=data.get(k);
        if(!(x instanceof JsonPrimitive p && p.isNumber())||!p.getAsString().matches("[0-9]{1,9}"))
            throw new Problem(400,"无效编号或状态");
        return x.getAsInt();
    }
    void event(String action,String note) throws SQLException {
        db.update("INSERT INTO history(work_id,actor,action,note) VALUES(?,?,?,?)",id,role,action,note);
    }
    static void require(boolean ok,String reason){if(!ok)throw new Problem(409,reason);}
    void one(String sql,Object... args) throws SQLException {
        require(db.update(sql,args)==1,"请核对条目归属和状态");
    }
    // 送审和登记共用同一套检查。最少一项清单与一条实际用例，禁止空集合直接通过。
    void ready() throws SQLException {
        require(!db.has("SELECT 1 FROM issue WHERE work_id=? AND resolution='' LIMIT 1",id),"请先复测并关闭未解决的缺陷");
        require(db.has("SELECT 1 FROM criterion WHERE work_id=? LIMIT 1",id),"请至少添加一条验收条件");
        require(db.has("SELECT 1 FROM scenario WHERE work_id=? LIMIT 1",id),"请至少添加一条测试用例");
        require(!db.has("SELECT 1 FROM criterion WHERE work_id=? AND ok=0 LIMIT 1",id),"还有未核对的清单项");
        require(!db.has("SELECT 1 FROM scenario WHERE work_id=? AND result<>'通过' LIMIT 1",id),"请先使全部用例通过");
    }
    void execute(String path) throws SQLException {
        if(path.equals("add")){
            String title=field("title",80);
            db.update("INSERT INTO work(title,owner) VALUES(?,?)",title,field("owner",80));
            id=db.inserted();event("登记任务",title);return;
        }
        id=number("id");
        Store.Task parent=db.task(id,true);
        // 父行串行化后校验客户端看到的版本，阻止旧页面批准新的送审内容。
        require(parent.revision()==number("revision"),"任务已更新，请刷新后核对");
        db.update("UPDATE work SET revision=revision+1 WHERE id=?",id);
        if(path.equals("reopen")){
            require(parent.done()==1,"任务已处于待验收状态");
            String reason=text("reason");
            db.update("UPDATE work SET done=0,evidence='' WHERE id=?",id);
            db.update("UPDATE criterion SET ok=0 WHERE work_id=?",id);
            db.update("UPDATE scenario SET result='待测',actual='' WHERE work_id=?",id);
            db.update("UPDATE decision SET status='待修订',note='请按新内容复核' WHERE work_id=?",id);
            event("重新打开",reason);return;
        }
        require(parent.done()==0,"已登记成果，请先重新打开");
        var rows=db.list("SELECT status FROM decision WHERE work_id=?",id);
        String status=rows.isEmpty()?"":rows.get(0).getAsJsonObject().get("status").getAsString();
        // 先使旧评审失效。后续任何一步失败，整个事务连同这条事件一起回滚。
        if(Set.of("待审","通过").contains(status)&&Set.of("issue","check","toggle","drop","case","run","plan","unplan").contains(path)){
            db.update("UPDATE decision SET status='待修订',note='请按新内容复核' WHERE work_id=?",id);
            event("评审失效","验收内容变化，请重新送审");
        }
        switch(path){
            case "plan" -> {
                String due=text("due"),pri=text("priority");
                try {if(LocalDate.parse(due).getYear()<1000||due.length()!=10)throw new IllegalArgumentException();}
                catch(RuntimeException ex){throw new Problem(400,"日期无效");}
                if(!Set.of("紧急","普通").contains(pri))throw new Problem(400,"优先级无效");
                db.update("INSERT INTO plan VALUES(?,?,?) ON DUPLICATE KEY UPDATE due=?,priority=?",id,due,pri,due,pri);
                event("排期",due+" · "+pri);
            }
            case "unplan" -> {one("DELETE FROM plan WHERE work_id=?",id);event("取消排期",text("note"));}
            case "issue" -> {
                String problem=text("problem");
                db.update("INSERT INTO issue(work_id,problem) VALUES(?,?)",id,problem);
                event("登记缺陷 #"+db.inserted(),problem);
            }
            case "resolve" -> {
                int item=number("issue");String fix=text("resolution");
                one("UPDATE issue SET resolution=? WHERE id=? AND work_id=? AND resolution=''",fix,item,id);
                event("关闭缺陷 #"+item,fix);
            }
            case "check" -> {
                String label=text("note");
                db.update("INSERT INTO criterion(work_id,label) VALUES(?,?)",id,label);
                event("新增清单 #"+db.inserted(),label);
            }
            case "toggle" -> {
                int item=number("item"),ok=number("ok");
                if(ok>1)throw new Problem(400,"状态无效");
                one("UPDATE criterion SET ok=? WHERE id=? AND work_id=? AND ok<>?",ok,item,id,ok);
                event((ok==1?"已核对":"取消核对")+" #"+item,text("note"));
            }
            case "drop" -> {
                int item=number("item");
                one("DELETE FROM criterion WHERE id=? AND work_id=?",item,id);
                event("移除清单 #"+item,text("note"));
            }
            case "case" -> {
                String steps=text("steps"),expected=text("expected");
                db.update("INSERT INTO scenario(work_id,steps,expected) VALUES(?,?,?)",id,steps,expected);
                event("新增用例 #"+db.inserted(),steps+" → "+expected);
            }
            case "run" -> {
                String result=text("result"),actual=text("note");int item=number("item");
                if(!Set.of("通过","失败").contains(result))throw new Problem(400,"结果无效");
                one("UPDATE scenario SET actual=?,result=? WHERE id=? AND work_id=?",actual,result,item,id);
                event("用例 #"+item+" · "+result,actual);
            }
            case "assess" -> {
                String next=text("status"),msg=text("note");
                if(next.equals("待审")){
                    require(!Set.of("待审","通过").contains(status),"请勿重复送审");ready();
                }else require(status.equals("待审")&&Set.of("撤回","退回","通过").contains(next),"只能处理待审请求");
                db.update("INSERT INTO decision VALUES(?,?,?) ON DUPLICATE KEY UPDATE status=?,note=?",id,next,msg,next,msg);
                event("评审 · "+next,msg);
            }
            case "finish" -> {
                String evidence=text("evidence");ready();
                require(status.equals("通过"),"请完成本次评审");
                db.update("UPDATE work SET done=1,evidence=? WHERE id=?",evidence,id);
                event("登记成果",evidence);
            }
            default -> throw new Problem(404,"未知操作");
        }
    }
}
