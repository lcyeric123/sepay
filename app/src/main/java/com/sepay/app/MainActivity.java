package com.sepay.app;

// sepay 原生安卓程序：完全不用網頁、不用瀏覽器、不用 WebView。
// 界面是原生 Java，NFC 用安卓原生 API，資料經 API 存伺服器（worker.js）。
// 開卡／扣款／充值：先調 API 由伺服器生成要寫入卡的內容，拍卡寫入成功後再 commit。

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.graphics.Color;
import android.nfc.NdefMessage;
import android.nfc.NdefRecord;
import android.nfc.NfcAdapter;
import android.nfc.Tag;
import android.nfc.tech.Ndef;
import android.nfc.tech.NdefFormatable;
import android.os.Bundle;
import android.text.InputType;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public class MainActivity extends Activity implements NfcAdapter.ReaderCallback {
    private EditText serverField, userField, passField, adminField;
    private EditText accountField, balanceField, amountField, searchField;
    private TextView status;
    private NfcAdapter adapter;
    private boolean merchantMode = true;
    private boolean loggedIn = false;
    private JSONObject currentCard = null;
    private String pendingWriteText = null;
    private String pendingTxId = null;
    private String pendingLabel = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        merchantMode = !"user".equals(BuildConfig.APP_MODE);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(48, 48, 48, 48);
        root.setBackgroundColor(Color.parseColor("#0B1020"));

        TextView title = new TextView(this);
        title.setText(merchantMode ? "sepay 商戶版" : "sepay 用戶版");
        title.setTextColor(Color.WHITE);
        title.setTextSize(28);
        root.addView(title);

        TextView sub = new TextView(this);
        sub.setText("原生程序 · NFC 拍卡 · 伺服器儲存");
        sub.setTextColor(Color.parseColor("#93A4C7"));
        root.addView(sub);

        serverField = field(root, "伺服器網址", BuildConfig.SERVER_URL, false);
        button(root, "Chrome 模式開啟網站（只開此站）", v -> openInChrome());
        if (merchantMode) {
            userField = field(root, "用戶", "", false);
            passField = field(root, "密碼", "", true);
            button(root, "登入", v -> login());

            accountField = field(root, "開卡帳號（留空由伺服器生成）", "", false);
            balanceField = field(root, "開卡初始餘額", "100", false);
            balanceField.setInputType(InputType.TYPE_CLASS_NUMBER);
            button(root, "開卡（伺服器生成，拍卡寫入）", v -> openCard());

            button(root, "讀取卡片", v -> {
                pendingWriteText = null;
                setStatus("請貼近卡片讀取...");
            });

            amountField = field(root, "金額", "10", false);
            amountField.setInputType(InputType.TYPE_CLASS_NUMBER);
            button(root, "扣款", v -> transaction("spend", false));
            button(root, "充值", v -> transaction("recharge", false));
            adminField = field(root, "管理員密碼（強制操作用）", "", true);
            button(root, "強制扣款", v -> transaction("spend", true));
            button(root, "強制充值", v -> transaction("recharge", true));
        } else {
            button(root, "讀取卡片查餘額", v -> {
                pendingWriteText = null;
                setStatus("請貼近卡片讀取...");
            });
        }

        searchField = field(root, "卡號搜索", "", false);
        button(root, "卡號搜索", v -> searchCard());

        status = new TextView(this);
        status.setTextColor(Color.WHITE);
        status.setTextSize(16);
        status.setPadding(0, 32, 0, 0);
        status.setText(merchantMode ? "請先登入" : "請拍卡或輸入卡號搜索");
        root.addView(status);

        ScrollView scroll = new ScrollView(this);
        scroll.addView(root);
        setContentView(scroll);

        adapter = NfcAdapter.getDefaultAdapter(this);
        if (adapter == null) setStatus("此裝置沒有 NFC");
        else if (!adapter.isEnabled()) setStatus("請先開啟手機 NFC");
    }

    private EditText field(LinearLayout root, String hint, String value, boolean password) {
        TextView label = new TextView(this);
        label.setText(hint);
        label.setTextColor(Color.parseColor("#93A4C7"));
        label.setPadding(0, 24, 0, 4);
        root.addView(label);
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setText(value);
        e.setTextColor(Color.WHITE);
        e.setHintTextColor(Color.GRAY);
        if (password) e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        root.addView(e);
        return e;
    }

    private void button(LinearLayout root, String text, android.view.View.OnClickListener listener) {
        Button b = new Button(this);
        b.setText(text);
        b.setOnClickListener(listener);
        root.addView(b);
    }

    // Chrome 內核不能打包入 APK；Web NFC 只有真 Chrome 有。
    // 此掣用手機已安裝的 Chrome 開啟本網站，限制只開伺服器網址。
    private void openInChrome() {
        String url = server() + (merchantMode ? "/" : "/user");
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
        intent.setPackage("com.android.chrome");
        try {
            startActivity(intent);
        } catch (Exception e) {
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
            } catch (Exception e2) {
                setStatus("找不到 Chrome：" + e2.getMessage());
            }
        }
    }

    private void setStatus(String text) {
        runOnUiThread(() -> status.setText(text));
    }

    private String server() {
        String s = serverField.getText().toString().trim();
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }

    private JSONObject authBody() throws Exception {
        JSONObject b = new JSONObject();
        b.put("user", userField.getText().toString().trim());
        b.put("password", passField.getText().toString());
        return b;
    }

    private interface ApiCallback { void done(JSONObject result, String error); }

    private void api(String path, JSONObject body, ApiCallback callback) {
        new Thread(() -> {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(server() + path).openConnection();
                c.setRequestMethod("POST");
                c.setConnectTimeout(15000);
                c.setReadTimeout(15000);
                c.setRequestProperty("content-type", "application/json");
                c.setDoOutput(true);
                try (OutputStream o = c.getOutputStream()) {
                    o.write(body.toString().getBytes(StandardCharsets.UTF_8));
                }
                int code = c.getResponseCode();
                InputStream in = code >= 200 && code < 300 ? c.getInputStream() : c.getErrorStream();
                StringBuilder sb = new StringBuilder();
                if (in != null) {
                    try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = r.readLine()) != null) sb.append(line);
                    }
                }
                String text = sb.toString();
                if (!text.trim().startsWith("{")) {
                    callback.done(null, "伺服器未部署新 worker.js，API 未生效，請先在 Cloudflare 重新部署");
                    return;
                }
                JSONObject result = new JSONObject(text);
                callback.done(result, null);
            } catch (Exception e) {
                callback.done(null, e.getMessage());
            }
        }).start();
    }

    private void login() {
        try {
            setStatus("登入中...");
            api("/api/app/login", authBody(), (result, error) -> {
                if (error != null) { setStatus("網絡錯誤：" + error); return; }
                loggedIn = result.optBoolean("ok");
                setStatus(loggedIn ? "登入成功，可以開卡／拍卡" : "登入失敗：" + result.optString("error"));
            });
        } catch (Exception e) { setStatus("錯誤：" + e.getMessage()); }
    }

    private boolean requireLogin() {
        if (!loggedIn) { setStatus("請先登入"); return false; }
        return true;
    }

    private void openCard() {
        if (!requireLogin()) return;
        try {
            JSONObject body = authBody();
            body.put("account", accountField.getText().toString().trim());
            body.put("balance", parseInt(balanceField, 0));
            setStatus("向伺服器申請開卡...");
            api("/api/app/card/open", body, (result, error) -> {
                if (error != null) { setStatus("網絡錯誤：" + error); return; }
                if (!result.optBoolean("ok")) { setStatus("開卡失敗：" + result.optString("error")); return; }
                pendingTxId = result.optString("txId");
                pendingWriteText = result.optString("cardText");
                pendingLabel = "開卡";
                JSONObject card = result.optJSONObject("card");
                setStatus("伺服器已生成帳號 " + (card == null ? "" : card.optString("a")) + "，請貼近空白卡寫入...");
            });
        } catch (Exception e) { setStatus("錯誤：" + e.getMessage()); }
    }

    private void transaction(String type, boolean force) {
        if (!requireLogin()) return;
        if (currentCard == null) { setStatus("請先讀取卡片"); return; }
        try {
            JSONObject body = authBody();
            body.put("card", currentCard);
            body.put("amount", parseInt(amountField, 0));
            body.put("type", type);
            body.put("force", force);
            if (force) body.put("adminPassword", adminField.getText().toString());
            setStatus("向伺服器申請" + ("spend".equals(type) ? "扣款" : "充值") + "...");
            api("/api/app/card/transaction", body, (result, error) -> {
                if (error != null) { setStatus("網絡錯誤：" + error); return; }
                if (!result.optBoolean("ok")) {
                    if (result.optBoolean("needForce")) {
                        setStatus(result.optString("message") + "\n請輸入管理員密碼，再按強制" + ("spend".equals(type) ? "扣款" : "充值"));
                    } else {
                        setStatus("失敗：" + result.optString("error"));
                    }
                    return;
                }
                pendingTxId = result.optString("txId");
                pendingWriteText = result.optString("cardText");
                pendingLabel = "spend".equals(type) ? "扣款" : "充值";
                JSONObject card = result.optJSONObject("card");
                setStatus("伺服器已計算新餘額 " + (card == null ? "" : card.optInt("b")) + "，請貼近卡片寫入...");
            });
        } catch (Exception e) { setStatus("錯誤：" + e.getMessage()); }
    }

    private void searchCard() {
        try {
            JSONObject body = new JSONObject();
            body.put("account", searchField.getText().toString().trim());
            setStatus("搜索中...");
            api("/api/app/card/search", body, (result, error) -> {
                if (error != null) { setStatus("網絡錯誤：" + error); return; }
                if (!result.optBoolean("ok")) { setStatus("搜索失敗：" + result.optString("error")); return; }
                setStatus("卡號 " + result.optString("account") + "\n餘額 " + result.optInt("balance"));
            });
        } catch (Exception e) { setStatus("錯誤：" + e.getMessage()); }
    }

    private int parseInt(EditText field, int fallback) {
        try { return Integer.parseInt(field.getText().toString().trim()); }
        catch (Exception e) { return fallback; }
    }

    private void commitPending() {
        try {
            JSONObject body = authBody();
            body.put("txId", pendingTxId);
            String label = pendingLabel;
            api("/api/app/card/commit", body, (result, error) -> {
                if (error != null) { setStatus("卡已寫入，但伺服器確認失敗：" + error); return; }
                if (!result.optBoolean("ok")) { setStatus("卡已寫入，但伺服器確認失敗：" + result.optString("error")); return; }
                JSONObject card = result.optJSONObject("card");
                currentCard = card;
                pendingTxId = null;
                pendingWriteText = null;
                setStatus(label + "完成\n帳號 " + card.optString("a") + "\n餘額 " + card.optInt("b") + "\n序號 " + card.optInt("n"));
            });
        } catch (Exception e) { setStatus("錯誤：" + e.getMessage()); }
    }

    private void verifyReadCard(JSONObject card) {
        if (!merchantMode) {
            setStatus("帳號 " + card.optString("a") + "\n餘額 " + card.optInt("b") + "\n序號 " + card.optInt("n"));
            return;
        }
        if (!loggedIn) {
            setStatus("帳號 " + card.optString("a") + "\n餘額 " + card.optInt("b") + "\n序號 " + card.optInt("n") + "\n（未登入，未向伺服器核對）");
            return;
        }
        try {
            JSONObject body = authBody();
            body.put("card", card);
            api("/api/app/card/read", body, (result, error) -> {
                if (error != null) { setStatus("讀卡成功，但伺服器核對失敗：" + error); return; }
                setStatus("帳號 " + card.optString("a") + "\n餘額 " + card.optInt("b") + "\n序號 " + card.optInt("n")
                        + "\n" + result.optString("message"));
            });
        } catch (Exception e) { setStatus("錯誤：" + e.getMessage()); }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (adapter != null) {
            adapter.enableReaderMode(this, this,
                    NfcAdapter.FLAG_READER_NFC_A | NfcAdapter.FLAG_READER_NFC_B
                            | NfcAdapter.FLAG_READER_NFC_F | NfcAdapter.FLAG_READER_NFC_V
                            | NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK,
                    null);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (adapter != null) adapter.disableReaderMode(this);
    }

    @Override
    public void onTagDiscovered(Tag tag) {
        try {
            if (pendingWriteText != null) {
                writeTag(tag, pendingWriteText);
                setStatus("卡片寫入成功，正在通知伺服器...");
                commitPending();
            } else {
                String text = readTag(tag);
                if (text == null || text.isEmpty()) { setStatus("讀取完成：空卡或無文字記錄"); return; }
                JSONObject card = new JSONObject(text);
                currentCard = card;
                verifyReadCard(card);
            }
        } catch (Exception e) {
            setStatus("NFC 失敗：" + e.getMessage());
        }
    }

    private String readTag(Tag tag) throws Exception {
        Ndef ndef = Ndef.get(tag);
        if (ndef == null) return "";
        ndef.connect();
        try {
            NdefMessage msg = ndef.getNdefMessage();
            if (msg == null || msg.getRecords().length == 0) return "";
            NdefRecord record = msg.getRecords()[0];
            byte[] payload = record.getPayload();
            if (record.getTnf() == NdefRecord.TNF_WELL_KNOWN
                    && java.util.Arrays.equals(record.getType(), NdefRecord.RTD_TEXT)) {
                int langLength = payload[0] & 0x3f;
                return new String(payload, 1 + langLength, payload.length - 1 - langLength, StandardCharsets.UTF_8);
            }
            return new String(payload, StandardCharsets.UTF_8);
        } finally {
            ndef.close();
        }
    }

    private void writeTag(Tag tag, String text) throws Exception {
        NdefMessage message = new NdefMessage(new NdefRecord[]{NdefRecord.createTextRecord("en", text)});
        Ndef ndef = Ndef.get(tag);
        if (ndef != null) {
            ndef.connect();
            try {
                if (!ndef.isWritable()) throw new Exception("卡片不可寫入");
                if (message.getByteArrayLength() > ndef.getMaxSize()) throw new Exception("資料超過卡片容量");
                ndef.writeNdefMessage(message);
            } finally {
                ndef.close();
            }
            return;
        }
        NdefFormatable formatable = NdefFormatable.get(tag);
        if (formatable != null) {
            formatable.connect();
            try {
                formatable.format(message);
            } finally {
                formatable.close();
            }
            return;
        }
        throw new Exception("此卡不支援 NDEF 寫入");
    }
}
