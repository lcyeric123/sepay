package com.sepay.app;
import android.app.Activity; import android.app.PendingIntent; import android.content.Intent; import android.content.IntentFilter;
import android.graphics.Color; import android.nfc.NdefMessage; import android.nfc.NdefRecord; import android.nfc.NfcAdapter; import android.nfc.Tag; import android.nfc.tech.Ndef;
import android.os.Bundle; import android.view.View; import android.widget.Button; import android.widget.EditText; import android.widget.LinearLayout; import android.widget.ScrollView; import android.widget.TextView;
import java.io.BufferedReader; import java.io.InputStreamReader; import java.io.OutputStream; import java.net.HttpURLConnection; import java.net.URL; import java.nio.charset.StandardCharsets;
public class MainActivity extends Activity {
  TextView status; EditText user, pass, amount; NfcAdapter adapter; String cardText="", pendingWrite=null;
  protected void onCreate(Bundle b){ super.onCreate(b);
    LinearLayout root=new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(48,48,48,48); root.setBackgroundColor(Color.parseColor("#0B1020"));
    TextView title=new TextView(this); title.setText("sepay 商戶版"); title.setTextColor(Color.WHITE); title.setTextSize(28); root.addView(title);
    user=field(root,"用戶"); pass=field(root,"密碼"); pass.setInputType(129); amount=field(root,"金額");
    Button login=btn(root,"登入"); Button read=btn(root,"讀取卡片"); Button spend=btn(root,"扣款"); Button recharge=btn(root,"充值");
    status=new TextView(this); status.setTextColor(Color.WHITE); status.setText("請登入"); root.addView(status);
    ScrollView scroll=new ScrollView(this); scroll.addView(root); setContentView(scroll);
    adapter=NfcAdapter.getDefaultAdapter(this);
    login.setOnClickListener(v->api("/api/login","{\"user\":\""+user.getText()+"\",\"password\":\""+pass.getText()+"\"}"));
    read.setOnClickListener(v->status.setText("請貼近卡片讀取..."));
    spend.setOnClickListener(v->change(-Math.abs(Integer.parseInt(amount.getText().toString()))));
    recharge.setOnClickListener(v->change(Math.abs(Integer.parseInt(amount.getText().toString()))));
  }
  EditText field(LinearLayout r,String hint){ EditText e=new EditText(this); e.setHint(hint); e.setTextColor(Color.WHITE); e.setHintTextColor(Color.GRAY); r.addView(e); return e; }
  Button btn(LinearLayout r,String t){ Button b=new Button(this); b.setText(t); r.addView(b); return b; }
  void change(int delta){
    try{
      org.json.JSONObject c=new org.json.JSONObject(cardText);
      c.put("b",c.getInt("b")+delta); c.put("n",c.getInt("n")+1);
      pendingWrite=c.toString(); status.setText("請貼近卡片寫入...");
    }catch(Exception e){ status.setText("請先讀取卡片"); }
  }
  void api(String path,String body){
    new Thread(()->{ try{
      HttpURLConnection c=(HttpURLConnection)new URL(BuildConfig.SERVER_URL+path).openConnection();
      c.setRequestMethod("POST"); c.setRequestProperty("content-type","application/json"); c.setDoOutput(true);
      OutputStream o=c.getOutputStream(); o.write(body.getBytes(StandardCharsets.UTF_8)); o.close();
      BufferedReader r=new BufferedReader(new InputStreamReader(c.getInputStream())); String line=r.readLine();
      runOnUiThread(()->status.setText(line!=null&&line.contains("\"ok\":true")?"登入成功":"登入失敗"));
    }catch(Exception e){ runOnUiThread(()->status.setText("網絡錯誤")); } }).start();
  }
  protected void onResume(){ super.onResume();
    if(adapter!=null){ Intent i=new Intent(this,getClass()).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
      PendingIntent pi=PendingIntent.getActivity(this,0,i,PendingIntent.FLAG_MUTABLE);
      adapter.enableForegroundDispatch(this,pi,new IntentFilter[]{new IntentFilter(NfcAdapter.ACTION_TAG_DISCOVERED)},null); } }
  protected void onPause(){ super.onPause(); if(adapter!=null) adapter.disableForegroundDispatch(this); }
  protected void onNewIntent(Intent intent){ super.onNewIntent(intent);
    Tag tag=intent.getParcelableExtra(NfcAdapter.EXTRA_TAG); if(tag==null) return;
    try{ Ndef ndef=Ndef.get(tag); ndef.connect();
      if(pendingWrite!=null){ ndef.writeNdefMessage(new NdefMessage(new NdefRecord[]{NdefRecord.createTextRecord("en",pendingWrite)}));
        cardText=pendingWrite; pendingWrite=null; status.setText("寫入成功："+cardText);
      }else{ NdefMessage msg=ndef.getNdefMessage();
        if(msg!=null&&msg.getRecords().length>0){ byte[] p=msg.getRecords()[0].getPayload(); int lang=p[0]&0x3f;
          cardText=new String(p,1+lang,p.length-1-lang,StandardCharsets.UTF_8); status.setText("讀取成功："+cardText); } }
      ndef.close();
    }catch(Exception e){ status.setText("NFC 失敗："+e.getMessage()); } }
}
