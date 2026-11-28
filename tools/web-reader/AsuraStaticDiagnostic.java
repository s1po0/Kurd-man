package com.kurdman.app;

/** Fixed public homepage only. No user content, login, bypass or Android-device claim. */
public final class AsuraStaticDiagnostic {
    public static void main(String[] args) {
        if(!"true".equals(System.getenv("GITHUB_ACTIONS"))||!"github-hosted".equals(System.getenv("RUNNER_ENVIRONMENT")))
            throw new IllegalStateException("Disposable hosted runner only");
        try {
            StaticWebPage page=new StaticWebTransport().page("https://asurascans.com",new PinnedHttpsClient.Cancellation());
            System.out.println("ASURA_STATIC_DIAGNOSTIC=loaded links="+page.links.size()+" images="+page.images.size()+" capped="+page.truncated);
        } catch (Exception failed) {
            // Only fixed-fixture exception type and bounded message; never reader content.
            String message=failed.getMessage()==null?"":failed.getMessage().replace('\n',' ').replace('\r',' ');
            System.out.println("ASURA_STATIC_DIAGNOSTIC=failed type="+failed.getClass().getSimpleName()+" reason="+message.substring(0,Math.min(160,message.length())));
        }
        System.out.println("ASURA_STATIC_DIAGNOSTIC_SCOPE=homepage only; no Android, chapter, translation or security acceptance");
    }
}
