package com.kurdman.app;

import static org.junit.Assert.*;
import android.app.Application;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ListView;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;

/** Synthetic native view flow; no device, network, website or translation-quality claim. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk={26,34},application=Application.class)
@LooperMode(LooperMode.Mode.PAUSED)
public class StaticWebReaderActivityTest {
    public static class FakeReader extends StaticWebReaderActivity {
        volatile int pageLoads,previewLoads;
        @Override android.graphics.Bitmap fetchPreview(String url,PinnedHttpsClient.Cancellation cancel)throws IOException {
            previewLoads++;return android.graphics.Bitmap.createBitmap(4,4,android.graphics.Bitmap.Config.ARGB_8888);
        }
        @Override StaticWebPage fetchPage(String url,PinnedHttpsClient.Cancellation cancel)throws IOException {
            pageLoads++;String html="<title>Example</title><a href='/next'>Next chapter</a><img src='/one.png'>";
            return StaticWebPage.parse(url,"text/html",html.getBytes(StandardCharsets.UTF_8));
        }
        @Override StaticWebImport.Result fetchImages(List<String> images,File cache,PinnedHttpsClient.Cancellation cancel,StaticWebImport.Progress progress)throws IOException {
            File root=new File(cache,"web-reader"),session=new File(root,UUID.randomUUID().toString());if(!session.mkdirs())throw new IOException();
            File file=new File(session,"0001.png");try(FileOutputStream out=new FileOutputStream(file)){out.write(1);}
            return new StaticWebImport.Result(session,Collections.singletonList(file),0);
        }
    }
    public static class FailingReader extends FakeReader {
        @Override StaticWebPage fetchPage(String url,PinnedHttpsClient.Cancellation cancel)throws IOException {
            if(url.endsWith("/failed"))throw new IOException("Synthetic failure");
            return super.fetchPage(url,cancel);
        }
    }
    public static class DeniedReader extends FakeReader {
        @Override StaticWebPage fetchPage(String url,PinnedHttpsClient.Cancellation cancel)throws IOException {
            throw new PinnedHttpsClient.HttpStatusException(403);
        }
    }
    public static class ChapterReader extends FakeReader {
        volatile List<String> captured;
        @Override StaticWebPage fetchPage(String url,PinnedHttpsClient.Cancellation cancel)throws IOException {
            String html;
            if(url.endsWith("/source"))html="<title>Source</title><a href='/title'>A manhwa</a>";
            else if(url.endsWith("/title"))html="<title>A manhwa</title><a href='/chapter'>Chapter 1</a>";
            else if(url.endsWith("/chapter"))html="<title>Chapter 1</title><img src='/page1.png'><img src='/page2.png'>";
            else throw new IOException("Unknown fixture");
            return StaticWebPage.parse(url,"text/html",html.getBytes(StandardCharsets.UTF_8));
        }
        @Override StaticWebImport.Result fetchImages(List<String> images,File cache,PinnedHttpsClient.Cancellation cancel,StaticWebImport.Progress progress)throws IOException {
            captured=new java.util.ArrayList<>(images);return super.fetchImages(images,cache,cancel,progress);
        }
    }
    public static class SlowPreview extends FakeReader {
        final java.util.concurrent.CountDownLatch started=new java.util.concurrent.CountDownLatch(1), release=new java.util.concurrent.CountDownLatch(1);
        volatile android.graphics.Bitmap lateBitmap;
        @Override android.graphics.Bitmap fetchPreview(String url,PinnedHttpsClient.Cancellation cancel)throws IOException {
            started.countDown();try{release.await();}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IOException(e);}
            lateBitmap=android.graphics.Bitmap.createBitmap(4,4,android.graphics.Bitmap.Config.ARGB_8888);return lateBitmap;
        }
    }
    public static class SlowReader extends FakeReader {
        final java.util.concurrent.CountDownLatch started=new java.util.concurrent.CountDownLatch(1), release=new java.util.concurrent.CountDownLatch(1);
        volatile File lateSession;
        @Override StaticWebImport.Result fetchImages(List<String> images,File cache,PinnedHttpsClient.Cancellation cancel,StaticWebImport.Progress progress)throws IOException {
            started.countDown();try{release.await();}catch(InterruptedException e){Thread.currentThread().interrupt();throw new IOException(e);}
            StaticWebImport.Result result=super.fetchImages(images,cache,cancel,progress);lateSession=result.session;return result;
        }
    }
    private static void waitFor(java.util.function.BooleanSupplier condition)throws Exception {
        long until=System.currentTimeMillis()+5000;
        while(!condition.getAsBoolean()&&System.currentTimeMillis()<until){Shadows.shadowOf(Looper.getMainLooper()).idle();Thread.sleep(10);}
        Shadows.shadowOf(Looper.getMainLooper()).idle();assertTrue("Timed out",condition.getAsBoolean());
    }
    private static boolean hasWebView(View view){if(view instanceof WebView)return true;if(view instanceof ViewGroup){ViewGroup g=(ViewGroup)view;for(int i=0;i<g.getChildCount();i++)if(hasWebView(g.getChildAt(i)))return true;}return false;}
    @Test public void staticReaderActionsCenterTheirLabels(){
        org.robolectric.android.controller.ActivityController<FakeReader> controller=Robolectric.buildActivity(FakeReader.class).setup();
        try{FakeReader activity=controller.get();for(int id:new int[]{R.id.webReaderGo,R.id.webReaderTranslate,R.id.webReaderStop}){
            Button button=activity.findViewById(id);assertEquals(android.view.Gravity.CENTER,button.getGravity());
            assertTrue(button.getPaddingStart()>0);assertTrue(button.getPaddingEnd()>0);
        }}finally{controller.pause().stop().destroy();}
    }
    @Test public void opensStaticPageNavigatesAndReturnsPrivateImages()throws Exception {
        org.robolectric.android.controller.ActivityController<FakeReader> controller=Robolectric.buildActivity(FakeReader.class).setup();
        try{FakeReader activity=controller.get();assertFalse(hasWebView(activity.getWindow().getDecorView()));
            EditText address=activity.findViewById(R.id.webReaderAddress);address.setText("https://example.org/start");
            activity.findViewById(R.id.webReaderGo).performClick();ListView list=activity.findViewById(R.id.staticWebLinks);
            waitFor(()->list.getAdapter().getCount()==2);assertEquals("Next chapter",((android.widget.TextView)list.getAdapter().getView(0,null,list)).getText().toString());
            android.widget.CheckBox image=list.getAdapter().getView(1,null,list).findViewById(R.id.staticWebImageSelect);assertTrue(image.isChecked());image.setChecked(false);
            assertFalse(activity.findViewById(R.id.webReaderTranslate).isEnabled());image.setChecked(true);assertTrue(activity.findViewById(R.id.webReaderTranslate).isEnabled());
            list.performItemClick(list.getAdapter().getView(0,null,list),0,0);waitFor(()->address.getText().toString().equals("https://example.org/next")&&!activity.findViewById(R.id.webReaderStop).isEnabled());
            activity.onBackPressed();assertEquals("https://example.org/start",address.getText().toString());
            Button translate=activity.findViewById(R.id.webReaderTranslate);assertTrue(translate.isEnabled());translate.performClick();waitFor(activity::isFinishing);
            android.content.Intent result=Shadows.shadowOf(activity).getResultIntent();assertNotNull(result);
            assertEquals(1,result.getStringArrayListExtra(WebReaderActivity.EXTRA_FILES).size());
        }finally{controller.pause().stop().destroy();}
    }
    @Test public void siteRefusalShowsAccurateStatusAndRetainsAddress()throws Exception {
        android.content.Intent input=new android.content.Intent().putExtra(StaticWebReaderActivity.EXTRA_START_URL,"https://example.org/denied");
        org.robolectric.android.controller.ActivityController<DeniedReader> controller=Robolectric.buildActivity(DeniedReader.class,input).setup();
        try{DeniedReader activity=controller.get();
            waitFor(()->((android.widget.TextView)activity.findViewById(R.id.webReaderStatus)).getText().toString().equals(activity.getString(R.string.static_web_access_blocked)));
            assertEquals("https://example.org/denied",((EditText)activity.findViewById(R.id.webReaderAddress)).getText().toString());
            assertFalse(activity.findViewById(R.id.webReaderTranslate).isEnabled());
        }finally{controller.pause().stop().destroy();}
    }
    @Test public void failedInitialLoadKeepsAddressAndNeverOffersStaleImages()throws Exception {
        android.content.Intent input=new android.content.Intent().putExtra(StaticWebReaderActivity.EXTRA_START_URL,"https://example.org/failed");
        org.robolectric.android.controller.ActivityController<FailingReader> controller=Robolectric.buildActivity(FailingReader.class,input).setup();
        try{FailingReader activity=controller.get();EditText address=activity.findViewById(R.id.webReaderAddress);
            waitFor(()->((android.widget.TextView)activity.findViewById(R.id.webReaderStatus)).getText().toString().equals(activity.getString(R.string.web_error)));
            assertEquals("https://example.org/failed",address.getText().toString());
            assertEquals(0,((ListView)activity.findViewById(R.id.staticWebLinks)).getAdapter().getCount());
            assertFalse(activity.findViewById(R.id.webReaderTranslate).isEnabled());
        }finally{controller.pause().stop().destroy();}
    }
    @Test public void failedNavigationNeverTranslatesPreviousChapterAndBackRestoresIt()throws Exception {
        org.robolectric.android.controller.ActivityController<FailingReader> controller=Robolectric.buildActivity(FailingReader.class).setup();
        try{FailingReader activity=controller.get();EditText address=activity.findViewById(R.id.webReaderAddress);ListView list=activity.findViewById(R.id.staticWebLinks);
            address.setText("https://example.org/start");activity.findViewById(R.id.webReaderGo).performClick();
            waitFor(()->activity.findViewById(R.id.webReaderTranslate).isEnabled());
            address.setText("https://example.org/failed");assertFalse(activity.findViewById(R.id.webReaderTranslate).isEnabled());
            activity.findViewById(R.id.webReaderGo).performClick();
            waitFor(()->((android.widget.TextView)activity.findViewById(R.id.webReaderStatus)).getText().toString().equals(activity.getString(R.string.web_error)));
            assertEquals("https://example.org/failed",address.getText().toString());assertEquals(0,list.getAdapter().getCount());
            assertFalse(activity.findViewById(R.id.webReaderTranslate).isEnabled());activity.onBackPressed();
            assertEquals("https://example.org/start",address.getText().toString());assertTrue(activity.findViewById(R.id.webReaderTranslate).isEnabled());
        }finally{controller.pause().stop().destroy();}
    }
    @Test public void chooseSyntheticTitleChapterAndPagesForTranslation()throws Exception {
        android.content.Intent input=new android.content.Intent().putExtra(StaticWebReaderActivity.EXTRA_START_URL,"https://example.org/source");
        org.robolectric.android.controller.ActivityController<ChapterReader> controller=Robolectric.buildActivity(ChapterReader.class,input).setup();
        try{ChapterReader activity=controller.get();ListView list=activity.findViewById(R.id.staticWebLinks);EditText address=activity.findViewById(R.id.webReaderAddress);
            waitFor(()->address.getText().toString().endsWith("/source")&&!activity.findViewById(R.id.webReaderStop).isEnabled()&&list.getAdapter().getCount()==1);
            list.performItemClick(list.getAdapter().getView(0,null,list),0,0);
            waitFor(()->address.getText().toString().endsWith("/title")&&!activity.findViewById(R.id.webReaderStop).isEnabled());
            list.performItemClick(list.getAdapter().getView(0,null,list),0,0);
            waitFor(()->address.getText().toString().endsWith("/chapter")&&!activity.findViewById(R.id.webReaderStop).isEnabled()&&list.getAdapter().getCount()==2);
            android.widget.CheckBox first=list.getAdapter().getView(0,null,list).findViewById(R.id.staticWebImageSelect);
            assertTrue(first.isChecked());first.setChecked(false);
            activity.findViewById(R.id.webReaderTranslate).performClick();waitFor(activity::isFinishing);
            assertEquals(Collections.singletonList("https://example.org/page2.png"),activity.captured);
            assertEquals(1,Shadows.shadowOf(activity).getResultIntent().getStringArrayListExtra(WebReaderActivity.EXTRA_FILES).size());
        }finally{controller.pause().stop().destroy();}
    }
    @Test public void stopDiscardsLateImportWithoutReturningIt()throws Exception {
        org.robolectric.android.controller.ActivityController<SlowReader> controller=Robolectric.buildActivity(SlowReader.class).setup();
        SlowReader activity=controller.get();
        try{((EditText)activity.findViewById(R.id.webReaderAddress)).setText("https://example.org/start");activity.findViewById(R.id.webReaderGo).performClick();
            waitFor(()->activity.findViewById(R.id.webReaderTranslate).isEnabled());activity.findViewById(R.id.webReaderTranslate).performClick();
            assertTrue(activity.started.await(5,java.util.concurrent.TimeUnit.SECONDS));activity.findViewById(R.id.webReaderStop).performClick();activity.release.countDown();
            waitFor(()->activity.lateSession!=null&&!activity.lateSession.exists());assertFalse(activity.isFinishing());assertNull(Shadows.shadowOf(activity).getResultIntent());
        }finally{activity.release.countDown();controller.pause().stop().destroy();}
    }
    @Test public void previewRequiresExplicitTap()throws Exception {
        org.robolectric.android.controller.ActivityController<FakeReader> controller=Robolectric.buildActivity(FakeReader.class).setup();
        try{FakeReader activity=controller.get();((EditText)activity.findViewById(R.id.webReaderAddress)).setText("https://example.org/start");activity.findViewById(R.id.webReaderGo).performClick();
            ListView list=activity.findViewById(R.id.staticWebLinks);waitFor(()->list.getAdapter().getCount()==2);assertEquals(0,activity.previewLoads);
            android.app.Dialog previous=org.robolectric.shadows.ShadowDialog.getLatestDialog();View row=list.getAdapter().getView(1,null,list);row.findViewById(R.id.staticWebImagePreview).performClick();
            waitFor(()->activity.previewLoads==1&&org.robolectric.shadows.ShadowDialog.getLatestDialog()!=previous);
            assertTrue(org.robolectric.shadows.ShadowDialog.getLatestDialog().isShowing());org.robolectric.shadows.ShadowDialog.getLatestDialog().dismiss();
        }finally{controller.pause().stop().destroy();}
    }
    @Test public void stopDiscardsLatePreview()throws Exception {
        org.robolectric.android.controller.ActivityController<SlowPreview> controller=Robolectric.buildActivity(SlowPreview.class).setup();SlowPreview activity=controller.get();
        try{((EditText)activity.findViewById(R.id.webReaderAddress)).setText("https://example.org/start");activity.findViewById(R.id.webReaderGo).performClick();
            ListView list=activity.findViewById(R.id.staticWebLinks);waitFor(()->list.getAdapter().getCount()==2);
            android.app.Dialog previous=org.robolectric.shadows.ShadowDialog.getLatestDialog();list.getAdapter().getView(1,null,list).findViewById(R.id.staticWebImagePreview).performClick();
            assertTrue(activity.started.await(5,java.util.concurrent.TimeUnit.SECONDS));activity.findViewById(R.id.webReaderStop).performClick();activity.release.countDown();
            waitFor(()->activity.lateBitmap!=null&&activity.lateBitmap.isRecycled());assertSame(previous,org.robolectric.shadows.ShadowDialog.getLatestDialog());
        }finally{activity.release.countDown();controller.pause().stop().destroy();}
    }
    @Test public void approvedStartupUrlLoadsWithoutJavaScript()throws Exception {
        android.content.Intent intent=new android.content.Intent().putExtra(StaticWebReaderActivity.EXTRA_START_URL,"https://example.org/source");
        org.robolectric.android.controller.ActivityController<FakeReader> controller=Robolectric.buildActivity(FakeReader.class,intent).setup();
        try{FakeReader activity=controller.get();ListView list=activity.findViewById(R.id.staticWebLinks);
            waitFor(()->list.getAdapter().getCount()==2);assertEquals(1,activity.pageLoads);
            assertEquals("https://example.org/source",((EditText)activity.findViewById(R.id.webReaderAddress)).getText().toString());
        }finally{controller.pause().stop().destroy();}
    }
    @Test public void startupUrlMustPassUrlGate()throws Exception {
        android.content.Intent intent=new android.content.Intent().putExtra(StaticWebReaderActivity.EXTRA_START_URL,"https://127.0.0.1/");
        org.robolectric.android.controller.ActivityController<FakeReader> controller=Robolectric.buildActivity(FakeReader.class,intent).setup();
        try{FakeReader activity=controller.get();Shadows.shadowOf(Looper.getMainLooper()).idle();assertEquals(0,activity.pageLoads);
            assertEquals(activity.getString(R.string.web_invalid),((android.widget.TextView)activity.findViewById(R.id.webReaderStatus)).getText().toString());
        }finally{controller.pause().stop().destroy();}
    }
    @Test public void invalidUrlDoesNotInvokeFetcher()throws Exception {
        org.robolectric.android.controller.ActivityController<FakeReader> controller=Robolectric.buildActivity(FakeReader.class).setup();
        try{FakeReader activity=controller.get();((EditText)activity.findViewById(R.id.webReaderAddress)).setText("http://127.0.0.1/");
            activity.findViewById(R.id.webReaderGo).performClick();assertFalse(activity.findViewById(R.id.webReaderTranslate).isEnabled());
            assertEquals(activity.getString(R.string.web_invalid),((android.widget.TextView)activity.findViewById(R.id.webReaderStatus)).getText().toString());
        }finally{controller.pause().stop().destroy();}
    }
}
