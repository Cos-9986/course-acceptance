import jakarta.servlet.http.*;
import com.google.gson.*;
import java.util.*;

// 两个独立角色使用本次启动生成的口令，身份只取自服务器会话。角色不等同于个人签名。
final class Access {
    static final String AUTHOR="登记员", CHECKER="复核员";
    private static final Set<String> COMMON=Set.of("review","issue");
    private static final Set<String> AUTHOR_ONLY=Set.of("add","plan","unplan","check","drop","case","run","finish","reopen");
    private static final Set<String> CHECK_ONLY=Set.of("toggle","resolve");
    private static int failures;
    private static long retryAfter;

    static synchronized String login(HttpServletRequest request, JsonObject data) {
        if(retryAfter!=0 && System.nanoTime()-retryAfter<0) throw new Problem(429,"连续失败，请稍后再试");
        var value=data.get("pin");
        String pin=value instanceof JsonPrimitive p && p.isString()?p.getAsString():"";
        String role=pin.equals(System.getenv("AUTHOR_PIN"))?AUTHOR:pin.equals(System.getenv("CHECKER_PIN"))?CHECKER:null;
        if(role==null){
            if(++failures>=5){retryAfter=System.nanoTime()+30_000_000_000L;failures=0;}
            throw new Problem(401,"口令无效，请核对启动窗口");
        }
        failures=0;
        logout(request);
        var session=request.getSession(true);
        session.setMaxInactiveInterval(1800);
        session.setAttribute("role",role);
        return role;
    }
    static void logout(HttpServletRequest request){
        var old=request.getSession(false);
        if(old!=null) old.invalidate();
    }
    static String current(HttpServletRequest request){
        var session=request.getSession(false);
        if(session==null||session.getAttribute("role")==null)throw new Problem(401,"请使用本次启动的口令进入");
        return (String)session.getAttribute("role");
    }
    static void check(String role,String path,JsonObject input){
        if(COMMON.contains(path))return;
        boolean authorOnly;
        if("assess".equals(path)){
            if(!(input.get("status") instanceof JsonPrimitive p && p.isString()))
                throw new Problem(400,"评审状态无效");
            authorOnly=Set.of("待审","撤回").contains(p.getAsString());
        }else if(AUTHOR_ONLY.contains(path))authorOnly=true;
        else if(CHECK_ONLY.contains(path))authorOnly=false;
        else throw new Problem(404,"未知操作");
        if(!role.equals(authorOnly?AUTHOR:CHECKER)) throw new Problem(403,"当前角色不能执行此操作");
    }
}
