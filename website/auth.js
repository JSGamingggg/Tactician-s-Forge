/* TFT's Helper — Google sign-in (web equivalent of the app's GoogleAuthHelper).
   Firebase Auth (JS SDK) + Google provider, SAME Firebase project as the app,
   so the same Google account works on app and website. Favorites sync via
   Firestore users/{uid}/favorites — COMP favorites only, in the exact
   FavoriteCompDoc shape the app's firestore.rules allows. Champion / item /
   augment favorites stay local-only (there is no rules collection for them).
   Signed-out users keep local-only favorites in localStorage, exactly like
   the app's Guest Mode. If firebase-config.js is still a placeholder, sign-in
   is off and the button says so plainly — never a broken error. */
(function () {
  "use strict";
  var SDK = "https://www.gstatic.com/firebasejs/11.1.0";
  var cfg = (window.TFH_FIREBASE_CONFIG || {});
  var PLACEHOLDER = /PASTE_HERE/;
  var configured = !!(cfg.apiKey && cfg.appId && cfg.authDomain &&
    !PLACEHOLDER.test(cfg.apiKey) && !PLACEHOLDER.test(cfg.appId) && !PLACEHOLDER.test(cfg.authDomain));
  var fb = null;            // { app, auth, db, fns... } once the SDK loads
  var user = null;          // current Firebase user (null when signed out)
  var sdkLoading = null;    // in-flight SDK import promise
  var mergedForUid = null;  // uid we already merged cloud favorites for

  function toast(msg) { if (window.TFH && window.TFH.toast) window.TFH.toast(msg); }
  function esc(s) { return String(s == null ? "" : s).replace(/[&<>"']/g, function (c) { return { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]; }); }

  function sanitizeDocId(raw) {
    var id = String(raw || "").replace(/[^a-zA-Z0-9_\-]/g, "_").slice(0, 128);
    return id || ("item_" + Date.now());
  }

  /* ---------- SDK boot (only when configured) ---------- */
  function loadSdk() {
    if (!configured) return Promise.reject(new Error("setup-pending"));
    if (fb) return Promise.resolve(fb);
    if (sdkLoading) return sdkLoading;
    sdkLoading = Promise.all([
      import(SDK + "/firebase-app.js"),
      import(SDK + "/firebase-auth.js"),
      import(SDK + "/firebase-firestore.js")
    ]).then(function (mods) {
      var appMod = mods[0], authMod = mods[1], fsMod = mods[2];
      var app = appMod.initializeApp({
        apiKey: cfg.apiKey, authDomain: cfg.authDomain, projectId: cfg.projectId,
        storageBucket: cfg.storageBucket, messagingSenderId: cfg.messagingSenderId, appId: cfg.appId
      });
      var auth = authMod.getAuth(app);
      var db = (cfg.databaseId && cfg.databaseId !== "(default)")
        ? fsMod.getFirestore(app, cfg.databaseId) : fsMod.getFirestore(app);
      fb = { app: app, auth: auth, db: db, authMod: authMod, fsMod: fsMod };
      // Complete a redirect sign-in if we just came back from Google.
      return authMod.getRedirectResult(auth).catch(function () { return null; }).then(function () {
        authMod.onAuthStateChanged(auth, onAuthChanged);
        return fb;
      });
    }).catch(function (e) { sdkLoading = null; throw e; });
    return sdkLoading;
  }

  /* ---------- auth state ---------- */
  function onAuthChanged(u) {
    var was = user ? user.uid : null;
    user = u || null;
    paintAuthBtn();
    paintSyncCard();
    if (user && mergedForUid !== user.uid) {
      mergedForUid = user.uid;
      syncOnSignIn().catch(function (e) { toast("Cloud sync failed — favorites stay on this device."); });
    }
    if (!user) mergedForUid = null;
    if (was && !user) toast("Signed out — favorites stay on this device.");
  }

  function signIn() {
    if (!configured) { toast("Google sign-in isn't set up yet — favorites stay on this device for now."); return; }
    loadSdk().then(function () {
      var provider = new fb.authMod.GoogleAuthProvider();
      provider.setCustomParameters({ prompt: "select_account" });
      return fb.authMod.signInWithRedirect(fb.auth, provider);
    }).catch(function (e) {
      if (e && e.message === "setup-pending") { toast("Google sign-in isn't set up yet — favorites stay on this device for now."); return; }
      toast("Google sign-in failed — please try again.");
    });
  }
  function signOut() {
    if (!fb) { toast("Not signed in."); return; }
    fb.authMod.signOut(fb.auth).catch(function () { toast("Sign-out failed — please try again."); });
  }

  /* ---------- favorites sync (comps only) ---------- */
  function guideToDoc(g, uid, includeCreated) {
    /* New shape (set19_comps.json): hex [{unit,row,col}], playstyle,
       carryName, coreUnits, env. Old shape (guide JSON): finalComp
       [{apiName,boardIndex}], mainChampion.apiName, style. Both write the
       same FavoriteCompDoc the app's firestore.rules allows. */
    var coreUnits = (g.coreUnits || []).slice(0, 10);
    var hex = [];
    if (Array.isArray(g.hex)) {
      g.hex.forEach(function (h) {
        if (h.unit && h.row != null && h.col != null) hex.push((h.row * 7 + h.col) + ":" + h.unit);
        else if (h.unit) hex.push(h.unit);
      });
    } else if (Array.isArray(g.finalComp)) {
      g.finalComp.forEach(function (u) {
        var name = apiNameToDisplay(u.apiName);
        if (name && coreUnits.indexOf(name) < 0) coreUnits.push(name);
        if (u.boardIndex != null) hex.push(u.boardIndex + ":" + name);
      });
    }
    var mainName = g.carryName || (g.mainChampion ? apiNameToDisplay(g.mainChampion.apiName) : "Carry");
    var doc = {
      userId: uid,
      compId: sanitizeDocId(g.id),
      environment: g.env === "pbe" ? "PBE" : "LIVE",
      title: String(g.title || "Comp").trim().slice(0, 80),
      tier: ["S", "A", "B", "C", "X"].indexOf(g.tier) >= 0 ? g.tier : "C",
      playstyle: String(g.playstyle || g.style || "Flex").trim().slice(0, 40) || "Flex",
      carryName: String(mainName).trim().slice(0, 50) || "Carry",
      coreUnits: coreUnits.slice(0, 10),
      hexPositions: hex.slice(0, 10),
      pinnedToOverlay: false,
      updatedAt: fb.fsMod.serverTimestamp()
    };
    if (includeCreated) doc.createdAt = fb.fsMod.serverTimestamp();
    return doc;
  }
  // The app encodes hex positions with its own encoder; the web writes
  // "boardIndex:UnitName" strings, which satisfy the rules (list of <=10
  // strings <=160 chars). The app lists these docs fine; its overlay pin
  // decode may not understand web-written positions — pinnedToOverlay is
  // therefore always false for web-saved comps.
  function apiNameToDisplay(apiName) {
    if (window.TFH && window.TFH.apiNameToDisplay) return window.TFH.apiNameToDisplay(apiName);
    return String(apiName || "").replace(/^DA_(\d+_)?/, "").replace(/_/g, " ");
  }

  function syncCompToCloud(compId) {
    if (!fb || !user) return Promise.resolve();
    var TFH = window.TFH;
    var g = (TFH.guides || []).find(function (x) { return x.id === compId; });
    if (!g) return Promise.resolve();
    var fav = TFH.favs.comps.indexOf(compId) >= 0;
    var ref = fb.fsMod.doc(fb.db, "users", user.uid, "favorites", sanitizeDocId(compId));
    if (!fav) return fb.fsMod.deleteDoc(ref).catch(function () { /* already gone */ });
    return fb.fsMod.getDoc(ref).then(function (snap) {
      if (snap.exists()) {
        return fb.fsMod.setDoc(ref, guideToDoc(g, user.uid, false), { merge: true });
      }
      return fb.fsMod.setDoc(ref, guideToDoc(g, user.uid, true));
    }).catch(function () { toast("Could not sync that comp — it stays saved on this device."); });
  }

  function syncOnSignIn() {
    var TFH = window.TFH;
    var colRef = fb.fsMod.collection(fb.db, "users", user.uid, "favorites");
    return fb.fsMod.getDocs(colRef).then(function (snap) {
      var cloudIds = {};
      snap.forEach(function (d) { var data = d.data() || {}; if (data.compId) cloudIds[data.compId] = true; });
      var changed = false;
      // Cloud -> local: add any cloud comp the device doesn't have.
      Object.keys(cloudIds).forEach(function (id) {
        if (TFH.guides.some(function (g) { return g.id === id; }) && TFH.favs.comps.indexOf(id) < 0) {
          TFH.favs.comps.push(id); changed = true;
        }
      });
      // Local -> cloud: upload any local comp favorite missing from the cloud.
      var uploads = TFH.favs.comps.filter(function (id) { return !cloudIds[id]; })
        .map(function (id) { return syncCompToCloud(id); });
      return Promise.all(uploads).then(function () {
        if (changed) { TFH.saveFavs(); if (TFH.route) TFH.route(); }
        toast("Signed in — comp favorites synced with the app.");
      });
    });
  }

  /* ---------- UI ---------- */
  function paintAuthBtn() {
    var b = document.getElementById("authBtn");
    if (!b) return;
    if (user) {
      var label = (user.displayName || user.email || "?").trim().charAt(0).toUpperCase();
      b.textContent = label;
      b.classList.add("on");
      b.title = "Signed in as " + (user.displayName || user.email || "") + " — tap for favorites";
    } else {
      b.textContent = "👤";
      b.classList.remove("on");
      b.title = configured ? "Sign in with Google" : "Google sign-in — setup pending";
    }
  }
  function paintSyncCard() {
    var el = document.getElementById("syncCard");
    if (!el) return;
    if (!configured) {
      el.innerHTML = '<div class="notice">Google sign-in isn\'t set up yet — favorites stay on this device for now. (Setup: paste the Firebase web app config into <b>firebase-config.js</b> and add this site\'s domain in Firebase → Authentication → Authorized domains.)</div>';
      return;
    }
    if (!user) {
      el.innerHTML = '<div class="card gold-border"><h3>☁️ Sync favorites with the app</h3>' +
        '<p class="meta">Sign in with the same Google account you use in TFT\'s Helper. Comp favorites sync between the website and the app — champions, items and augments stay on this device only.</p>' +
        '<div class="btn-row"><button class="btn gold" id="syncSignIn">Sign in with Google</button></div></div>';
      var s = document.getElementById("syncSignIn");
      if (s) s.addEventListener("click", signIn);
      return;
    }
    el.innerHTML = '<div class="card teal-border"><h3>☁️ Synced as ' + esc(user.displayName || "Tactician") + '</h3>' +
      '<p class="meta">' + esc(user.email || "") + ' · comp favorites sync with the app.</p>' +
      '<div class="btn-row"><button class="btn ghost" id="syncSignOut">Sign out</button></div></div>';
    var o = document.getElementById("syncSignOut");
    if (o) o.addEventListener("click", signOut);
  }

  /* ---------- public API ---------- */
  window.TFHAuth = {
    configured: configured,
    isSignedIn: function () { return !!user; },
    currentUser: function () { return user; },
    signIn: signIn,
    signOut: signOut,
    paintAuthBtn: paintAuthBtn,
    paintSyncCard: paintSyncCard,
    onLocalFavChange: function (kind, id) {
      if (kind !== "comps" || !user || !fb) return;
      loadSdk().then(function () { return syncCompToCloud(id); }).catch(function () { /* local copy is safe */ });
    }
  };

  // Wire the header button + repaint after navigation.
  document.addEventListener("click", function (e) {
    if (e.target && e.target.id === "authBtn") {
      if (user) { location.hash = "#/favs"; } else { signIn(); }
    }
  });
  window.addEventListener("hashchange", function () { paintAuthBtn(); paintSyncCard(); });
  if (configured) { loadSdk().catch(function () { /* stays in guest mode */ }); }
  paintAuthBtn();
})();
