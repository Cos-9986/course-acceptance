import com.google.gson.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Set;

// 只保留可核对的字段。禁止写请求头、操作人、响应标识、提示词、模型原文和异常详情。
final class CloudReceipt {
    private static final Path dir=Path.of(".run");
    static void reserve(){
        try {
            Files.createFile(dir.resolve("bailian-request-started.flag"));
        } catch(Exception e) {
            throw new Problem(409,"无法登记单次调用或已有尝试，请先核查本次用量");
        }
    }
    static JsonObject summarize(int status, String body) {
        var out=new JsonObject();
        out.addProperty("time",Instant.now().toString());
        out.addProperty("status",status);
        out.addProperty("requestedModel","qwen3.5-35b-a3b");
        out.addProperty("usageVerified",false);
        if(status!=200)return out;
        try {
            var root=JsonParser.parseString(body).getAsJsonObject();
            String model=root.get("model").getAsString();
            if(model.matches("qwen3[.]5-35b-a3b(-[0-9]{4}-[0-9]{2}-[0-9]{2})?"))
                out.addProperty("reportedModel",model);
            var choice=root.getAsJsonArray("choices").get(0).getAsJsonObject();
            var finish=choice.get("finish_reason");
            if(finish!=null && !finish.isJsonNull() && Set.of("stop","length","content_filter").contains(finish.getAsString()))
                out.addProperty("finish",finish.getAsString());
            String answer=Advisor.parse(body,true);
            out.addProperty("answerSHA256",HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(answer.getBytes(StandardCharsets.UTF_8))));
            var usage=root.getAsJsonObject("usage");
            int input=usage.get("prompt_tokens").getAsBigDecimal().intValueExact();
            int output=usage.get("completion_tokens").getAsBigDecimal().intValueExact();
            int total=usage.get("total_tokens").getAsBigDecimal().intValueExact();
            if(input>0 && output>=0 && (long)input+output==total){
                out.addProperty("input",input);out.addProperty("output",output);
                out.addProperty("total",total);out.addProperty("usageVerified",true);
            }
        }catch(Exception ignored){ /* 缺失或不一致的字段不作推断。 */ }
        return out;
    }
    static void write(int status,String body){
        try {
            Files.writeString(dir.resolve("bailian-result.json"),summarize(status,body).toString(),StandardOpenOption.CREATE_NEW);
        }catch(Exception e){
            throw new Problem(502,"收到响应但未能保存核验记录，请勿重复请求");
        }
    }
}
