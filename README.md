# X

NFC 拍卡餘額系統（NTAG213），商戶版扣款充值、用戶版睇餘額，賬本存 Cloudflare KV 或 D1。

## 第一次使用

1. 將 `worker.js` 部署到 Cloudflare Workers。
2. 綁定儲存：KV 變數名 `LEDGER`，或 D1 變數名 `DB`。
3. 新增兩個變數：
   - `STORAGE`（儲存方式）：填 `kv`、`d1` 或 `ls`（ls = 本地儲存 localStorage）
   - `TITLE`（標題）：填你自己個名，例如 `sepay`（頁面入面嘅 X 會換成呢個名）
   - `SECRET`（密鑰）：商戶密鑰，寫入賬本要帶呢條密鑰；卡上面嘅簽名 k 都係用佢計
   - `USER`：用戶名單，例如 `["user1","user2"]`
   - `USERPASS`：用戶密碼，例如 `{"user1":"123456","user2":"123456"}`
   - `ADMINPASSWORD`（管理員密碼）：登入系統同強制扣款嗰陣要入嘅密碼
4. 商戶版開根目錄，用戶版開 `/user`，密鑰計算器開 `/calc`。
