package com.kurdman.app;

/** Fixed public homepages only. No user content, login, bypass or Android-device claim. */
public final class AsuraStaticDiagnostic {
    public static void main(String[] args) {
        if(!"true".equals(System.getenv("GITHUB_ACTIONS"))||!"github-hosted".equals(System.getenv("RUNNER_ENVIRONMENT")))
            throw new IllegalStateException("Disposable hosted runner only");
        String[][] fixtures={
                {"control", "https://mdn.github.io/dom-examples/history-api/index.html"},
                {"asura", "https://asurascans.com"},
                {"comico", "https://comico.moe"},
                {"kingofshojo", "https://kingofshojo.com"},
                {"achymanga", "https://achymanga.online"}
        };
        for(String[] fixture:fixtures) {
            try {
                StaticWebPage page=new StaticWebTransport().page(fixture[1],new PinnedHttpsClient.Cancellation());
                System.out.println("STATIC_SITE_DIAGNOSTIC="+fixture[0]+" loaded links="+page.links.size()+" images="+page.images.size()+" capped="+page.truncated);
            } catch (Exception failed) {
                // No response body, server error text, URLs or reader content.
                String status=failed instanceof PinnedHttpsClient.HttpStatusException?" status="+((PinnedHttpsClient.HttpStatusException)failed).status:"";
                System.out.println("STATIC_SITE_DIAGNOSTIC="+fixture[0]+" failed type="+failed.getClass().getSimpleName()+status);
            }
        }
        System.out.println("STATIC_SITE_DIAGNOSTIC_SCOPE=fixed homepages only; no Android, chapter, translation or security acceptance");
    }
}
