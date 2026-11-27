# NEToday Production Push Notification System (Android + WordPress + FCM HTTP v1)

Complete production setup, installation, testing, and deployment guide for automatic push notifications between **https://netoday.in/** (WordPress on Hostinger) and **NEToday Android (`in.netoday.app`)** via **Firebase Cloud Messaging (FCM) HTTP v1 API**.

---

## 1. Architecture & Security Boundary

```
WordPress (Hostinger: https://netoday.in/)
  └─ Plugin: NEToday App Manager (/wordpress-plugin/netoday-app-manager/)
       ├─ Automatic hooks: transition_post_status + post_updated + wp_after_insert_post
       ├─ Atomic MySQL dedup table (wp_netoday_push_dedup) + Real delivery logs (wp_netoday_push_logs)
       ├─ Reads Service Account JSON strictly OUTSIDE public_html via wp-config.php
       ├─ Mints short-lived RS256 OAuth 2.0 Bearer token (cached 50 min)
       ▼
Firebase Cloud Messaging HTTP v1 API
  └─ POST https://fcm.googleapis.com/v1/projects/gen-lang-client-0141872699/messages:send
       ├─ Uses FCM condition: `'netoday_all' in topics || '<category>' in topics` (zero duplicate alerts)
       ├─ Or targeted single-device token for safe testing
       ▼
NEToday Android App (in.netoday.app)
  ├─ Auto-subscribes to `netoday_all` + default public categories (NO sign-in required)
  ├─ Requests Android 13+ POST_NOTIFICATIONS runtime permission on first launch
  ├─ NetodayMessagingService deduplicates by `event_id`, saves to Room Notification History, prefetches post
  └─ Notification tap validates `post_id` / `https://netoday.in/...` and opens ArticleDetailScreen directly
```

**Verified Security Safeguards:**
- Zero Firebase private keys or server credentials are stored in the Android APK or assets.
- Deprecated legacy FCM Server Keys are NOT used — strictly OAuth 2.0 + FCM HTTP v1 API.
- Service account JSON is placed outside `public_html` (`chmod 600`) and referenced via `wp-config.php`.
- Every WordPress admin action enforces `manage_options` / `publish_posts`, CSRF nonces, input allowlisting, output escaping, and `$wpdb->prepare()` parameterized queries.

---

## 2. Firebase Project & FCM Setup Instructions

Your Android app (`app/google-services.json`) is already configured for:
- **Android Package:** `in.netoday.app`
- **Firebase Project ID:** `gen-lang-client-0141872699`
- **Firebase Project Number:** `552448425344`

### Step-by-Step Firebase Console Configuration
1. Open [Firebase Console](https://console.firebase.google.com/) and select project **`gen-lang-client-0141872699`**.
2. Go to **Project Settings → Cloud Messaging** and confirm **Firebase Cloud Messaging API (V1)** is **Enabled**.
3. Go to **Project Settings → Service Accounts** (or Google Cloud IAM & Admin → Service Accounts):
   - Recommended least-privilege approach: create a dedicated service account (e.g., `netoday-wp-fcm-sender`) with ONLY the role **`Firebase Cloud Messaging API Admin`** (`roles/firebasecloudmessaging.admin`).
   - Or click **Generate new private key** under Firebase Admin SDK.
4. Download the generated JSON file and rename it to `firebase-service-account.json`. **Never commit this file to Git or upload it inside `public_html`.**

---

## 3. Hostinger WordPress Installation Instructions

### A. Upload Service Account JSON Outside Webroot (Hostinger hPanel)
1. Log in to **Hostinger hPanel → Files → File Manager** (or SSH).
2. Navigate ONE level **above** `public_html` (your home directory, e.g. `/home/u123456789/`).
3. Create a private folder named `secure_keys` (permissions `700`).
4. Upload `firebase-service-account.json` inside `/home/u123456789/secure_keys/firebase-service-account.json`.
5. Set file permissions on `firebase-service-account.json` to **`600`** (owner read/write only — never publicly accessible over HTTP).

### B. Configure `wp-config.php`
Open `public_html/wp-config.php` and add the following lines directly above `/* That's all, stop editing! Happy publishing. */`:

```php
define( 'NETODAY_FIREBASE_PROJECT_ID', 'gen-lang-client-0141872699' );
define( 'NETODAY_FIREBASE_SA_PATH', '/home/u123456789/secure_keys/firebase-service-account.json' );
```
*(Replace `u123456789` with your actual Hostinger account username shown in File Manager.)*

### C. Install & Activate `NEToday App Manager` Plugin
1. Compress the `/wordpress-plugin/netoday-app-manager/` directory from this repository into `netoday-app-manager.zip` (ensuring the root folder inside the ZIP is `netoday-app-manager/`).
2. In WordPress Admin (`https://netoday.in/wp-admin/`), go to **Plugins → Add New → Upload Plugin**.
3. Upload `netoday-app-manager.zip` and click **Install Now → Activate**.
4. Open **NEToday App** from the left WordPress Admin menu (`admin.php?page=netoday-app-manager`).
5. Click **Verify Live Firebase OAuth** in the top-right header:
   - You MUST see a green confirmation banner: `Connected to Firebase Cloud Messaging HTTP v1 API (Project: gen-lang-client-0141872699). OAuth 2.0 Bearer token verified.`
   - Confirm there are zero red configuration errors or yellow webroot warnings.

---

## 4. Topic & Category Matrix (Exact Android ↔ WordPress Match)

| Topic Key | Display Name | Android Notification Channel | Default Subscribed |
| :--- | :--- | :--- | :---: |
| `netoday_all` | NEToday All Updates (General) | `netoday_job_alerts` (HIGH) | **Yes** |
| `tripura_govt_jobs` | Tripura Government Jobs | `netoday_job_alerts` (HIGH) | **Yes** |
| `northeast_govt_jobs` | Northeast Government Jobs | `netoday_job_alerts` (HIGH) | **Yes** |
| `all_india_govt_jobs` | All India Government Jobs | `netoday_job_alerts` (HIGH) | **Yes** |
| `banking_jobs` | Banking Jobs | `netoday_job_alerts` (HIGH) | Optional |
| `ssc_upsc` | SSC and UPSC | `netoday_job_alerts` (HIGH) | Optional |
| `admit_cards` | Admit Cards | `netoday_exam_alerts` (HIGH) | **Yes** |
| `results` | Results | `netoday_exam_alerts` (HIGH) | **Yes** |
| `answer_keys` | Answer Keys | `netoday_exam_alerts` (HIGH) | Optional |
| `scholarships` | Scholarships | `netoday_announcements` (DEFAULT) | Optional |
| `education_updates` | Education Updates | `netoday_announcements` (DEFAULT) | Optional |

### FCM HTTP v1 Payload Contract
```json
{
  "message": {
    "condition": "'netoday_all' in topics || 'tripura_govt_jobs' in topics",
    "notification": {
      "title": "NEToday – Latest Job Update",
      "body": "TPSC Combined Recruitment 2026 Notification Out"
    },
    "data": {
      "post_id": "3417",
      "article_id": "3417",
      "article_url": "https://netoday.in/tpsc-combined-recruitment-2026/",
      "notification_type": "new_post",
      "category": "tripura_govt_jobs",
      "topic": "tripura_govt_jobs",
      "timestamp": "1764220800",
      "event_id": "wp_3417_new_post",
      "title": "NEToday – Latest Job Update",
      "body": "TPSC Combined Recruitment 2026 Notification Out",
      "image_url": "https://netoday.in/wp-content/uploads/2026/11/tpsc.jpg"
    },
    "android": {
      "priority": "HIGH",
      "ttl": "86400s",
      "collapse_key": "netoday_post_3417",
      "notification": {
        "channel_id": "netoday_job_alerts",
        "sound": "default",
        "color": "#0B2D5C"
      }
    }
  }
}
```

---

## 5. Complete 10-Step End-to-End Testing Workflow

1. **Install NEToday Android App** (`in.netoday.app`) on a physical Android device (or Google Play-enabled emulator) running Android 12–16.
2. **Allow Notification Permission**: After the 2-second splash screen, tap **Allow** when prompted for Android 13+ notification permission (no Google Sign-In required).
3. **Confirm FCM Token Registration**: Open **Profile → Push Notification Alerts**, verify status shows **"Device registered for public alerts"**, and tap **Copy** next to **FCM Device Token**.
4. **Send Safe Single-Device Test Push from WordPress**:
   - In WordPress Admin → **NEToday App → Send Test Notification**, choose **Single Android Device Token**, paste the copied token, select a published post for deep-link testing, and click **Send Test Notification**.
   - Verify the WordPress banner shows a real Google FCM Message ID (`projects/gen-lang-client-0141872699/messages/...`, `HTTP 200`) and appears in **Notification Delivery Logs**.
   - Confirm the notification arrives on Android with the NEToday icon and title `NEToday – Latest Job Update`.
5. **Test Automatic New Post Publication**:
   - In WordPress Admin, create a **Draft** post (confirm NO push is sent while saving draft/autosaving).
   - Click **Publish**.
6. **Confirm Automatic Delivery**:
   - Check **NEToday App → Notification Delivery Logs** for a `new_post` row with `OK (200)` and an `fcm_message_id`.
   - Confirm Android receives **exactly one** notification (even if subscribed to both `netoday_all` and the post's category).
7. **Test Existing Published Post Update**:
   - First verify that clicking **Update** without changing content does **NOT** send a push.
   - Enable **Published Post Updates** in **NEToday App → Automatic Settings** (or check **"Send push notification on Save / Update"** in the post editor sidebar), edit the post title or content meaningfully, and click **Update**.
8. **Confirm Update Behavior**:
   - Verify a single `post_update` entry appears in Delivery Logs with `OK (200)` and Android displays the updated notification without duplicates.
9. **Verify Deep Linking on Notification Tap**:
   - Tap the notification on Android and confirm `ArticleDetailScreen` opens directly to the exact matching article (not Home or an external browser).
   - Verify the alert is also recorded in the in-app **Notification History** bell screen and marked read.
10. **Verify Foreground & Background Behavior**:
    - Repeat Step 4 while the NEToday app is **open on screen** (foreground — handled by `NetodayMessagingService.onMessageReceived`) AND while the app is **closed / swiped away** (background/killed — handled by system tray + `MainActivity.onCreate` deep-link launch).

---

## 6. Production Deployment Checklist

- [ ] Firebase Cloud Messaging API (V1) enabled in project `gen-lang-client-0141872699`.
- [ ] Service Account JSON placed **outside `public_html`** with `chmod 600` (zero yellow security warnings in plugin dashboard).
- [ ] `NETODAY_FIREBASE_PROJECT_ID` and `NETODAY_FIREBASE_SA_PATH` defined in `wp-config.php`.
- [ ] **Verify Live Firebase OAuth** returns green `OAuth 2.0 Bearer token verified`.
- [ ] Automatic Notifications = **ON**, New Post Publication = **ON**, Audience Mode = **General + Category Condition**.
- [ ] Single-device test notification received in **foreground** and **background**, and tapping opens the exact article.
- [ ] Draft save, autosave, revision, private post, and unchanged update verified to send **zero** notifications.
- [ ] New post publication verified to send **exactly one** notification with `HTTP 200` logged in `wp_netoday_push_logs`.
- [ ] Release Android APK/AAB signed with release keystore and SHA-1/SHA-256 registered in Firebase Console.
