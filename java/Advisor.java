import java.net.URI;
import java.net.http.*;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import com.google.gson.*;

// 业务层只接收一段提示。云端模式固定虚构题目，不读取用户录入的标题作为外发内容。
final class Advisor {
    static final String DEMO="图书检索框为空";
    private static final AtomicBoolean used=new AtomicBoolean();
    private static final AtomicBoolean busy=new AtomicBoolean();
    static String mode(){
        return switch(System.getenv().getOrDefault("AI_MODE","off")){
            case "local" -> "本机 Qwen";
            case "bailian" -> "百炼 · 固定样例";
            default -> "未启用";
        };
    }
    static JsonObject payload(String title,boolean cloud){
        var body=new JsonObject();
        var messages=new JsonArray();
        var m=new JsonObject();
        m.addProperty("role","user");
        m.addProperty("content","用中文给出一条验收建议。写出输入、操作、预期提示。任务："+(cloud?DEMO:title));
        messages.add(m);body.add("messages",messages);body.addProperty("stream",false);
        if(cloud){
            body.addProperty("model","qwen3.5-35b-a3b");body.addProperty("max_tokens",128);
            body.addProperty("enable_thinking",false);
        }else{
            body.addProperty("model","qwen2.5:0.5b-instruct");body.addProperty("keep_alive",0);
            body.add("options",JsonParser.parseString("{\"num_thread\":2,\"temperature\":0.1,\"num_predict\":96}"));
        }
        return body;
    }
    static String advise(String title){
        String mode=mode();
        if("未启用".equals(mode))throw new Problem(503,"AI 未启用，请手动核对输入、步骤和预期");
        boolean remote=mode.startsWith("百炼");
        var req=HttpRequest.newBuilder().header("Content-Type","application/json");
        if(remote){
            // 仅供使用者另行确认零扣费及授权后启用。应用不从文件导入任何凭据。
            String key=LocalConsent.consume(title);
            if(key==null||key.isBlank())throw new Problem(503,"未配置第三方接口，未发送请求");
            if(!used.compareAndSet(false,true))throw new Problem(429,"本次启动已经尝试过一次");
            LocalConsent.reserveExternal();
            CloudReceipt.reserve();
            req.uri(URI.create("https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions"));
            try{req.header("Authorization","Bearer "+key);}
            catch(IllegalArgumentException ex){throw new Problem(503,"接口配置异常，已取消");}
        }else req.uri(URI.create("http://127.0.0.1:17564/api/chat"));
        if(!busy.compareAndSet(false,true))throw new Problem(429,"已有建议正在生成");
        try{return send(req,payload(title,remote),remote,Duration.ofSeconds(remote?12:35));}
        finally{busy.set(false);}
    }
    // 不向前端透传服务商原文错误、请求头、网络地址或异常栈。
    static String send(HttpRequest.Builder req,JsonObject data,boolean cloud,Duration timeout){
        try(var client=HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(4)).followRedirects(HttpClient.Redirect.NEVER).build()){
            var request=req.timeout(timeout).POST(HttpRequest.BodyPublishers.ofString(data.toString())).build();
            var response=client.send(request,HttpResponse.BodyHandlers.ofString());
            if(cloud && URI.create("https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions").equals(response.uri()))
                CloudReceipt.write(response.statusCode(),response.body());
            switch(response.statusCode()){
                case 401,403 -> throw new Problem(502,"AI 授权未通过，请改用手工核对");
                case 429 -> throw new Problem(429,"AI 限流或额度不足，已停止请求");
                case 200 -> {return (cloud?"百炼 · 固定样例":"本机 Qwen")+"建议 · "+parse(response.body(),cloud);}
                default -> throw new Problem(502,"服务暂不可用，请手动核对");
            }
        }catch(Problem p){throw p;}
        catch(HttpTimeoutException ex){throw new Problem(504,"AI 等待超时，已停止，请手动核对");}
        catch(InterruptedException ex){Thread.currentThread().interrupt();throw new Problem(503,"建议已中断");}
        catch(Exception ex){throw new Problem(502,"未收到有效建议，请核对本机服务或手动验收");}
    }
    static String parse(String body,boolean remote){
        JsonObject obj=JsonParser.parseString(body).getAsJsonObject();
        if(remote)obj=obj.getAsJsonArray("choices").get(0).getAsJsonObject();
        var value=obj.getAsJsonObject("message").get("content");
        if(!(value instanceof JsonPrimitive p && p.isString()))throw new IllegalArgumentException();
        String answer=p.getAsString().strip();
        if(answer.isBlank()||answer.length()>1200)throw new IllegalArgumentException();
        if(remote&&java.util.regex.Pattern.compile("(?i)sk-|bearer|authorization|api[_ ]?key|https?:|@|[0-9]{11}|[a-z0-9_-]{28}").matcher(answer).find())
            throw new IllegalArgumentException();
        return answer;
    }
}
