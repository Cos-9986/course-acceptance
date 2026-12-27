import java.net.*;
import java.net.http.*;
import java.time.Duration;
import java.nio.charset.StandardCharsets;
import com.sun.net.httpserver.HttpServer;

// 模拟端只监听随机回环端口，不使用第三方凭据。输出仅限测试编号、状态和结论。
public class Protocol {
    public static void main(String[] args) throws Exception {
        var data=Advisor.payload("不可发送的占位内容",true);
        if(data.toString().contains("不可发送")||!data.toString().contains(Advisor.DEMO))throw new AssertionError();
        try{Advisor.advise("测试");throw new AssertionError();}
        catch(Problem p){if(p.code!=503)throw p;}
        var fixture=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        fixture.createContext("/",x->{
            String path=x.getRequestURI().getPath();
            int code=Integer.parseInt(path.substring(1));
            x.getRequestBody().readAllBytes();
            try(x){
                if(code==408)try{Thread.sleep(650);}catch(InterruptedException ignore){Thread.currentThread().interrupt();}
                String msg="{\"message\":{\"content\":\"仅为离线样例\"}}";
                byte[] out=(code==200?"{\"choices\":["+msg+"]}":code==201?msg:code==202?"{\"choices\":[]}":"DO_NOT_ECHO").getBytes(StandardCharsets.UTF_8);
                x.sendResponseHeaders(code==201||code==202?200:code,out.length);
                x.getResponseBody().write(out);
            }
        });
        fixture.start();
        try{
            for(int[] test:new int[][]{{200,200},{201,200},{202,502},{401,502},{403,502},{429,429},{500,502},{408,504}}){
                int n=test[0];
                var req=HttpRequest.newBuilder(URI.create("http://127.0.0.1:"+fixture.getAddress().getPort()+"/"+n));
                int result;
                try{
                    String v=Advisor.send(req,data,n!=201,Duration.ofMillis(n==408?120:3000));
                    if(!v.contains("仅为离线样例"))throw new AssertionError();
                    result=200;
                }catch(Problem p){
                    if(p.getMessage().contains("DO_NOT_ECHO"))throw new AssertionError();
                    result=p.code;
                }
                if(result!=test[1])throw new AssertionError(n+" -> "+result);
                System.out.println("fixture "+n+" -> "+result);
            }
        }finally{fixture.stop(0);}
        System.out.println("PASS loopback only: fixed synthetic prompt, auth gate, schemas, redaction, errors and timeout");
    }
}
