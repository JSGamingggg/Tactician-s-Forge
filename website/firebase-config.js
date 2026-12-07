/* ============================================================================
   Tactician's Forge — Firebase web config.
   ----------------------------------------------------------------------------
   LIVE values from the Firebase console (4 Dec 23:35, verified):
     Project: gen-lang-client-0508736528 ("Default Gemini Project")
     Web app: "TFT's Helper Web" (Firebase Hosting not enabled)
     Google sign-in provider: already Enabled
     Authorized domains: 77-216-194-130.nip.io and js-tft.co.uk (both added).
   Resolution: the long ai-studio-android-tacticia-… value is the Firestore
   DATABASE ID (named database, region europe-west1/Belgium), NOT the project
   ID — that is why the console could not find the project at first.
   The apiKey here is a public browser key, not a secret — it only identifies
   the Firebase project; Firestore rules still enforce that a user can only
   read/write their own favourites.
   ========================================================================== */
window.TFH_FIREBASE_CONFIG = {
  apiKey: "AIzaSyAEwtYBB-k1hRcEZqwzBDIWuOr8FiPwV1Q",
  authDomain: "gen-lang-client-0508736528.firebaseapp.com",
  projectId: "gen-lang-client-0508736528",
  storageBucket: "gen-lang-client-0508736528.firebasestorage.app",
  messagingSenderId: "522425990747",
  appId: "1:522425990747:web:17212b383975c015b0897e",
  // Firestore database id. The Android app uses the NAMED database
  // ai-studio-android-tacticia-aee1379b-6eb2-44fc-ba55-fc27371f70f9
  // (region europe-west1), NOT the default database.
  databaseId: "ai-studio-android-tacticia-aee1379b-6eb2-44fc-ba55-fc27371f70f9"
};
