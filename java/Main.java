import jakarta.servlet.http.*;
import org.apache.catalina.startup.Tomcat;
import com.google.gson.*;
import java.io.*;
import java.nio.file.*;
import java.sql.*;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;

public class Main extends HttpServlet {
    static final String host="127.0.0.1:"+System.getenv("WEB_PORT");
    private static final Gson json=new Gson();
    private static final Map<String,String> assets=Map.of("/","index.html","/ui.js","ui.js","/ui.css","ui.css","/vue.global.prod.js","vue.global.prod.js");
    public static void main(String[] args) throws Exception {
        try(Store db=new Store()){db.schema();}
        var server=new Tomcat();
        server.setBaseDir(Path.of(".run/tomcat").toAbsolutePath().toString());
        server.setPort(Integer.parseInt(System.getenv("WEB_PORT")));
        var connector=server.getConnector();
        connector.setProperty("address","127.0.0.1");connector.setProperty("maxThreads","8");
        var context=server.addContext("",Path.of("web").toAbsolutePath().toString());
        context.setUseHttpOnly(true);
        context.setSessionCookieName("C6134S"+System.getenv("WEB_PORT"));
        context.setSessionTimeout(30);
        context.addServletContainerInitializer((classes,ctx)->ctx.setSessionTrackingModes(Set.of(jakarta.servlet.SessionTrackingMode.COOKIE)),Set.of());
        var cookies=new org.apache.tomcat.util.http.Rfc6265CookieProcessor();
        cookies.setSameSiteCookies("Strict");
        context.setCookieProcessor(cookies);
        Tomcat.addServlet(context,"course",new Main());
        context.addServletMappingDecoded("/*","course");
        server.start();
        System.out.println("READY http://"+host+"/");
        try {new BufferedReader(new InputStreamReader(System.in)).readLine();}
        finally {server.stop();server.destroy();}
    }
    @Override protected void service(HttpServletRequest req,HttpServletResponse res) throws IOException {
        res.setCharacterEncoding("UTF-8");res.setContentType("application/json");
        res.setHeader("Cache-Control","no-store");res.setHeader("X-Content-Type-Options","nosniff");
        res.setHeader("X-Frame-Options","DENY");
        String path=req.getRequestURI();
        Object result;
        try {
            if(!host.equals(req.getHeader("Host"))) throw new Problem(403,"仅限本机访问");
            if("GET".equals(req.getMethod())){
                if(assets.containsKey(path)){
                    res.setContentType(path.equals("/")?"text/html":path.endsWith(".css")?"text/css":"text/javascript");
                    Files.copy(Path.of("web",assets.get(path)),res.getOutputStream());return;
                }
                if(!path.equals("/state"))throw new Problem(404,"未找到入口");
                var role=Access.current(req);
                try(Store db=new Store()){
                    var data=db.snapshot();data.addProperty("role",role);result=data;
                }
            } else {
                if(!"POST".equals(req.getMethod())||!("http://"+host).equals(req.getHeader("Origin"))||
                   !"application/json".equalsIgnoreCase(req.getContentType()))throw new Problem(403,"来源或格式无效");
                byte[] input=req.getInputStream().readNBytes(4097);
                if(input.length>4096)throw new Problem(413,"请求过长");
                var raw=JsonParser.parseString(new String(input,UTF_8));
                if(!raw.isJsonObject())throw new Problem(400,"无效输入");
                var inputData=raw.getAsJsonObject();
                if(path.equals("/login"))result=Access.login(req,inputData);
                else if(path.equals("/logout")){Access.logout(req);result=true;}
                else {
                var role=Access.current(req);
                Access.check(role,path.substring(1),inputData);
                String prompt=null;
                try(Store db=new Store()){
                    var service=new Workflow(db,inputData,role);
                    if(path.equals("/review"))prompt=db.task(service.number("id"),false).title();
                    else {service.execute(path.substring(1));db.commit();}
                }
                // 模型等待期间不占用事务，不接受模型写入。
                result=prompt==null?Boolean.TRUE:Advisor.advise(prompt);
                }
            }
        } catch(Problem p){res.setStatus(p.code);result=p.getMessage();}
        catch(JsonParseException p){res.setStatus(400);result="请核对格式";}
        catch(SQLException e){
            if(e.getErrorCode()==1062){res.setStatus(409);result="该负责人已有同名任务";}
            else {res.setStatus(500);result="数据库操作失败";System.err.println("SQL "+e.getSQLState()+" "+e.getErrorCode());}
        }
        res.getWriter().write(json.toJson(result));
    }
}
