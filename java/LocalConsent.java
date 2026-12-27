// 组内协作版只保留拒绝逻辑，不收集凭据、不打开个人授权窗口。
final class LocalConsent {
    private LocalConsent(){}
    static String consume(String title){return null;}
    static void reserveExternal(){throw new IllegalStateException("协作版不提供云端授权");}
}
