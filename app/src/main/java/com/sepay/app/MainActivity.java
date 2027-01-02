package com.sepay.app;
import android.app.Activity; import android.app.PendingIntent; import android.content.Intent; import android.content.IntentFilter;
import android.nfc.NfcAdapter; import android.nfc.Tag; import android.nfc.tech.Ndef; import android.nfc.NdefMessage; import android.nfc.NdefRecord;
import android.os.Bundle; import android.webkit.JavascriptInterface; import android.webkit.WebSettings; import android.webkit.WebView;
import java.nio.charset.StandardCharsets;
public class MainActivity extends Activity {
  WebView web; NfcAdapter adapter; String pendingWrite=null;
  public class Bridge {
    @JavascriptInterface public void write(String text){ pendingWrite=text; }
  }
  protected void onCreate(Bundle b){ super.onCreate(b);
    web=new WebView(this); WebSettings s=web.getSettings(); s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true);
    web.addJavascriptInterface(new Bridge(),"AndroidNFC");
    web.getSettings().setUserAgentString("Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 Chrome/131 Mobile Safari/537.36"); web.loadUrl(BuildConfig.SERVER_URL); setContentView(web);
    adapter=NfcAdapter.getDefaultAdapter(this);
  }
  protected void onResume(){ super.onResume();
    if(adapter!=null){ Intent i=new Intent(this,getClass()).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
      PendingIntent pi=PendingIntent.getActivity(this,0,i,PendingIntent.FLAG_MUTABLE);
      adapter.enableForegroundDispatch(this,pi,new IntentFilter[]{new IntentFilter(NfcAdapter.ACTION_TAG_DISCOVERED)},null); }
  }
  protected void onPause(){ super.onPause(); if(adapter!=null) adapter.disableForegroundDispatch(this); }
  protected void onNewIntent(Intent intent){ super.onNewIntent(intent);
    Tag tag=intent.getParcelableExtra(NfcAdapter.EXTRA_TAG); if(tag==null) return;
    try{
      Ndef ndef=Ndef.get(tag); ndef.connect();
      if(pendingWrite!=null){
        NdefRecord rec=NdefRecord.createTextRecord("en",pendingWrite);
        ndef.writeNdefMessage(new NdefMessage(new NdefRecord[]{rec})); pendingWrite=null;
        web.evaluateJavascript("window.__nfcWritten&&window.__nfcWritten()",null);
      }else{
        NdefMessage msg=ndef.getNdefMessage(); String text="";
        if(msg!=null&&msg.getRecords().length>0){ byte[] p=msg.getRecords()[0].getPayload(); int lang=p[0]&0x3f; text=new String(p,1+lang,p.length-1-lang,StandardCharsets.UTF_8); }
        String esc=text.replace("\\","\\\\").replace("'","\\'");
        web.evaluateJavascript("window.__nfcRead&&window.__nfcRead('"+esc+"')",null);
      }
      ndef.close();
    }catch(Exception e){}
  }
}
