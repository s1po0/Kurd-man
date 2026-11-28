package com.kurdman.app;

import static org.junit.Assert.*;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.junit.Test;

/** Pure parser/URL contracts; these do not prove TLS or WebView isolation. */
public class PinnedHttpsClientTest {
    private static PinnedHttpsClient.Response parse(String wire,int limit) throws IOException {
        return PinnedHttpsClient.readResponse(new ByteArrayInputStream(wire.getBytes(StandardCharsets.ISO_8859_1)),limit);
    }
    private static void rejected(String wire,int limit) throws Exception {
        try {parse(wire,limit);fail("Expected response rejection");}catch(IOException expected){}
    }
    @Test public void allowsOnlyStrictHttpsDnsNamesAndDefaultPort() throws Exception {
        assertEquals("example.org",PinnedHttpsClient.checkedUrl("https://example.org/a?q=1").getHost());
        assertEquals("example.org",PinnedHttpsClient.checkedUrl("https://example.org:443/").getHost());
        for(String value:new String[]{"http://example.org/", "https://u:p@example.org/", "https://example.org:8443/",
                "https://127.0.0.1/", "https://[::1]/", "https://localhost/", "https://example.org/#secret",
                "https://example.org./", "https://example.org/\r\nHost: evil", "https://☃.test/", "file:///tmp/x"}) {
            try{PinnedHttpsClient.checkedUrl(value);fail(value);}catch(IOException expected){}
        }
    }
    @Test public void onlyNarrowNonSensitiveHeadersCanBeEmitted()throws Exception {
        java.util.Map<String,String> allowed=new java.util.LinkedHashMap<>();allowed.put("User-Agent","Koorix/1.0");allowed.put("Referer","https://example.org/reader");allowed.put("Accept","image/*");
        String wire=PinnedHttpsClient.buildRequest(PinnedHttpsClient.checkedUrl("https://cdn.example.org/image?q=1"),allowed);
        assertTrue(wire.startsWith("GET /image?q=1 HTTP/1.1\r\nHost: cdn.example.org\r\n"));
        assertTrue(wire.contains("user-agent: Koorix/1.0\r\n"));assertTrue(wire.contains("referer: https://example.org/reader\r\n"));
        assertTrue(wire.endsWith("Accept-Encoding: identity\r\nConnection: close\r\n\r\n"));
        for(String[] pair:new String[][]{{"Host","evil.example"},{"Cookie","token=x"},{"Authorization","Bearer secret"},{"User-Agent","a\r\nHost: evil"},{"Referer","http://127.0.0.1/"},{"Accept"," image/png"}}){
            try{PinnedHttpsClient.validatedHeaders(java.util.Collections.singletonMap(pair[0],pair[1]));fail(pair[0]);}catch(IOException expected){}
        }
        java.net.URI initial=PinnedHttpsClient.checkedUrl("https://example.org/a"),same=PinnedHttpsClient.checkedUrl("https://EXAMPLE.org/b"),other=PinnedHttpsClient.checkedUrl("https://other.example/b");
        assertTrue(PinnedHttpsClient.redirectHeaders(initial,same,allowed).containsKey("referer"));
        Map<String,String> stripped=PinnedHttpsClient.redirectHeaders(initial,other,allowed);assertFalse(stripped.containsKey("referer"));
        assertFalse(PinnedHttpsClient.redirectHeaders(other,initial,stripped).containsKey("referer"));
        allowed.put("accept","image/png");try{PinnedHttpsClient.validatedHeaders(allowed);fail();}catch(IOException expected){}
    }
    @Test public void boundedLengthAndChunkedBodiesWork() throws Exception {
        PinnedHttpsClient.Response a=parse("HTTP/1.1 200 OK\r\nContent-Type: image/png\r\nContent-Length: 5\r\n\r\nhello",5);
        assertEquals("image/png",a.contentType);assertEquals("hello",new String(a.body,StandardCharsets.US_ASCII));
        PinnedHttpsClient.Response b=parse("HTTP/1.1 200 OK\r\nContent-Type: text/html\r\nTransfer-Encoding: chunked\r\n\r\n2\r\nhe\r\n3;foo=bar\r\nllo\r\n0\r\n\r\n",5);
        assertEquals("hello",new String(b.body,StandardCharsets.US_ASCII));
    }
    @Test public void rejectedHttpStatusContainsOnlyNumericStatusAndNeverServerBody() throws Exception {
        try{parse("HTTP/1.1 403 private reason\r\nContent-Type: text/html\r\n\r\nprivate body",1024);fail();}
        catch(PinnedHttpsClient.HttpStatusException expected){assertEquals(403,expected.status);assertEquals("HTTP status 403",expected.getMessage());}
        rejected("HTTP/1.1 999 invalid\r\n\r\n",10);
    }
    @Test public void refusesRedirectCompressionAndAmbiguousFraming() throws Exception {
        rejected("HTTP/1.1 302 Found\r\nLocation: https://example.org/\r\n\r\n",10);
        rejected("HTTP/1.1 200 OK\r\nContent-Type: text/html\r\nContent-Encoding: gzip\r\n\r\nx",10);
        rejected("HTTP/1.1 200 OK\r\nContent-Type: text/html\r\nContent-Length: 1\r\nContent-Length: 1\r\n\r\nx",10);
        rejected("HTTP/1.1 200 OK\r\nContent-Type: text/html\r\nContent-Length: 1\r\nTransfer-Encoding: chunked\r\n\r\nx",10);
        rejected("HTTP/1.1 200 OK\r\nContent-Type: text/html\r\nTransfer-Encoding: gzip, chunked\r\n\r\nx",10);
    }
    @Test public void redirectsRequireOptInAndValidatedHttpsDestination() throws Exception {
        String wire="HTTP/1.1 302 Found\r\nLocation: https://cdn.example.org/asset.apk\r\nContent-Length: 0\r\n\r\n";
        rejected(wire,10);
        PinnedHttpsClient.Response r=PinnedHttpsClient.readResponse(new ByteArrayInputStream(wire.getBytes(StandardCharsets.US_ASCII)),10,true);
        assertEquals(302,r.status);assertEquals("https://cdn.example.org/asset.apk",r.location);assertNull(r.body);
        String longCsp=new String(new char[4200]).replace('\0','a');
        PinnedHttpsClient.Response large=PinnedHttpsClient.readResponse(new ByteArrayInputStream(("HTTP/1.1 302 Found\r\nContent-Security-Policy: "+longCsp+"\r\nLocation: /next\r\n\r\n").getBytes(StandardCharsets.US_ASCII)),10,true);
        assertEquals("/next",large.location);
        java.net.URI base=PinnedHttpsClient.checkedUrl("https://example.org/a/b");
        assertEquals("https://example.org/c",PinnedHttpsClient.redirectUrl(base,"../c"));
        for(String bad:new String[]{"http://example.org/a","https://127.0.0.1/a","https://user@example.org/a","https://example.org/#secret","javascript:alert(1)","https://example.org:8080/"}){
            try{PinnedHttpsClient.redirectUrl(base,bad);fail(bad);}catch(IOException expected){}
        }
        for(String bad:new String[]{"HTTP/1.1 302 Found\r\n\r\n","HTTP/1.1 302 Found\r\nLocation: https://a.test\r\nLocation: https://b.test\r\n\r\n",
                "HTTP/1.1 302 Found\r\nLocation: /a\r\nTransfer-Encoding: chunked\r\nContent-Length: 0\r\n\r\n"}){
            try{PinnedHttpsClient.readResponse(new ByteArrayInputStream(bad.getBytes(StandardCharsets.US_ASCII)),10,true);fail(bad);}catch(IOException expected){}
        }
    }
    @Test public void boundsAndTruncationCannotBecomeSuccessfulResponses() throws Exception {
        rejected("HTTP/1.1 200 OK\r\nContent-Type: text/html\r\nContent-Length: 5\r\n\r\nhello",4);
        rejected("HTTP/1.1 200 OK\r\nContent-Type: text/html\r\nContent-Length: 5\r\n\r\nhey",5);
        rejected("HTTP/1.1 200 OK\r\nContent-Type: text/html\r\nTransfer-Encoding: chunked\r\n\r\n5\r\nhello\r\n0\r\n\r\n",4);
        rejected("HTTP/1.1 200 OK\r\nContent-Type: text/html\r\nTransfer-Encoding: chunked\r\n\r\n5\r\nhe",5);
        rejected("HTTP/1.1 200 OK\r\nContent-Type: text/html\r\n\r\n",1);
    }
    @Test public void cancellationClosesSocketAndPreventsLateAttach() throws Exception {
        PinnedHttpsClient.Cancellation attached=new PinnedHttpsClient.Cancellation();
        java.net.Socket socket=new java.net.Socket();attached.attach(socket);attached.cancel();assertTrue(socket.isClosed());
        PinnedHttpsClient.Cancellation early=new PinnedHttpsClient.Cancellation();early.cancel();
        java.net.Socket late=new java.net.Socket();
        try{early.attach(late);fail("Cancelled fetch accepted socket");}catch(IOException expected){}
        assertTrue(late.isClosed());
        try{PinnedHttpsClient.get("https://example.org/",10,early);fail("Cancelled fetch started");}catch(IOException expected){}
    }
    @Test public void rejectsMalformedHeaderNamesNewlinesAndNonAscii() throws Exception {
        rejected("HTTP/1.1 200 OK\nContent-Type: text/html\n\nx",10);
        rejected("HTTP/1.1 200 OK\r\nContent Type: text/html\r\n\r\nx",10);
        rejected("HTTP/1.1 200 OK\r\nContent-Type: text/html\u0080\r\n\r\nx",10);
        rejected("HTTP/1.1 200 OK\r\n Content-Type: text/html\r\n\r\nx",10);
    }
}
