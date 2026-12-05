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
  var authResolved = false; // true once onAuthStateChanged has fired at least once
  var cloudDocIdByWebId = {}; // maps local web comp.id -> actual Firestore docId (handles app-created IDs)

  function toast(msg) { if (window.TFH && window.TFH.toast) window.TFH.toast(msg); }
  function esc(s) { return String(s == null ? "" : s).replace(/[&<>"']/g, function (c) { return { "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]; }); }
  function normKey(s) { return String(s || "").toLowerCase().replace(/[^a-z0-9]/g, ""); }

  function sanitizeDocId(raw) {
    var id = String(raw || "").replace(/[^a-zA-Z0-9_\-]/g, "_").slice(0, 128);
    return id || ("item_" + Date.now());
  }

  /* Strip the source prefix (e.g. guide_live_x / tftacademy_live_x /
     stats_live_x / metatft_live_x -> live_x) so app-saved and web-saved
     favorites for the exact same comp match seamlessly across devices. */
  function canonicalCompKey(id) {
    return String(id || "").toLowerCase().replace(/^[a-z0-9]+_(live|pbe)_/, "$1_");
  }

  function findMatchingWebComp(cloudDocId, data) {
    var guides = (window.TFH && window.TFH.guides) || [];
    var cid = (data && data.compId) || cloudDocId || "";
    var exact = guides.find(function (g) { return g.id === cid || sanitizeDocId(g.id) === cid; });
    if (exact) return exact;
    var canon = canonicalCompKey(cid);
    if (canon) {
      var byCanon = guides.find(function (g) { return canonicalCompKey(g.id) === canon; });
      if (byCanon) return byCanon;
    }
    var envNorm = String((data && data.environment) || "LIVE").toLowerCase();
    var titleNorm = normKey(data && data.title);
    if (titleNorm) {
      return guides.find(function (g) {
        return (g.env || "live").toLowerCase() === envNorm && normKey(g.title) === titleNorm;
      }) || null;
    }
    return null;
  }

  function whenDataReady() {
    if (window.TFH && window.TFH.ready && typeof window.TFH.ready.then === "function") {
      return window.TFH.ready;
    }
    return Promise.resolve();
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
      /* Login must stick: persist the session in this browser explicitly
         (browserLocalPersistence survives reloads and restarts) — set it
         at boot and again before every sign-in, never rely on the SDK
         default. If setting it fails, the default still applies. */
      var persist = authMod.setPersistence
        ? authMod.setPersistence(auth, authMod.browserLocalPersistence)
        : Promise.resolve();
      // Complete a redirect sign-in if we just came back from Google.
      return persist.catch(function () { /* default still applies */ }).then(function () {
        return authMod.getRedirectResult(auth).catch(function () { return null; });
      }).then(function () {
        authMod.onAuthStateChanged(auth, onAuthChanged);
        return fb;
      });
    }).catch(function (e) { sdkLoading = null; authResolved = true; paintAuthBtn(); throw e; });
    return sdkLoading;
  }

  /* ---------- auth state ---------- */
  function onAuthChanged(u) {
    var was = user ? user.uid : null;
    user = u || null;
    authResolved = true;
    paintAuthBtn();
    paintSyncCard();
    if (user && mergedForUid !== user.uid) {
      mergedForUid = user.uid;
      whenDataReady().then(function () {
        return syncOnSignIn();
      }).catch(function () {
        toast("Cloud sync failed — favorites stay on this device.");
      });
    }
    if (!user) {
      mergedForUid = null;
      cloudDocIdByWebId = {};
      linkedCache = null;
      linkedCacheUid = null;
    }
    if (was && !user) toast("Signed out — favorites stay on this device.");
    /* Tapping the avatar while signed out starts sign-in and then opens
       the profile (set by the authBtn handler below). Only on a fresh
       sign-in transition, never on a session restore. */
    if (user && !was && pendingProfileAfterSignIn) {
      pendingProfileAfterSignIn = false;
      location.hash = "#/profile";
    }
    /* The profile screen flips between its signed-out prompt and the
       signed-in view as soon as auth resolves — no manual reload after
       signing in or out. */
    if (location.hash === "#/profile" && window.TFH && window.TFH.route) {
      whenDataReady().then(function () {
        if (location.hash === "#/profile") window.TFH.route();
      });
    }
  }

  function signIn() {
    if (!configured) { toast("Google sign-in isn't set up yet — favorites stay on this device for now."); return; }
    loadSdk().then(function () {
      var provider = new fb.authMod.GoogleAuthProvider();
      provider.setCustomParameters({ prompt: "select_account" });
      var persist = fb.authMod.setPersistence
        ? fb.authMod.setPersistence(fb.auth, fb.authMod.browserLocalPersistence)
        : Promise.resolve();
      // Try popup first (reliable under modern third-party cookie blocking on
      // custom domains), falling back to redirect if popups are blocked.
      return persist.catch(function () { /* default still applies */ }).then(function () {
        return fb.authMod.signInWithPopup(fb.auth, provider);
      }).catch(function (err) {
        var code = (err && err.code) || "";
        if (code === "auth/popup-closed-by-user" || code === "auth/cancelled-popup-request") {
          return null;
        }
        if (code === "auth/popup-blocked" || code === "auth/operation-not-supported-in-this-environment") {
          return fb.authMod.signInWithRedirect(fb.auth, provider);
        }
        throw err;
      });
    }).catch(function (e) {
      if (e && e.message === "setup-pending") { toast("Google sign-in isn't set up yet — favorites stay on this device for now."); return; }
      toast("Google sign-in failed — please try again.");
    });
  }
  function signOut() {
    if (!fb) { toast("Not signed in."); return; }
    fb.authMod.signOut(fb.auth).catch(function () { toast("Sign-out failed — please try again."); });
  }

  /* ---------- linked LoL account (profile) ----------
     One doc: users/{uid}/linkedAccount/profile —
     {userId, gameName, tagLine, region, createdAt, updatedAt}.
     Owner-only (see firestore.rules isValidLinkedAccount). The Riot ID
     lives in Firebase, never in local storage, so it follows the account
     across devices — signing out never deletes it; signing back in reads
     it again. The website never resolves the Riot ID itself: match data
     comes from the server lookup backend (/api/player). */
  var LINKED_REGIONS = ["EUW", "EUNE", "NA", "BR", "LAN", "LAS", "KR", "JP", "OCE", "TR", "RU", "PH", "SG", "TH", "TW", "VN", "ME"];
  var linkedCache = null;      // last fetched linked account (or null)
  var linkedCacheUid = null;
  var pendingProfileAfterSignIn = false;

  function validateLinkedAccount(gameName, tagLine, region) {
    var g = String(gameName || "").trim();
    var t = String(tagLine || "").trim();
    var r = String(region || "").trim().toUpperCase();
    if (g.length < 3 || g.length > 16) return "Game name must be 3–16 characters.";
    if (!/^[A-Za-z0-9 ]+$/.test(g)) return "Game name may only use letters, numbers and spaces.";
    if (t.length < 3 || t.length > 5 || !/^[A-Za-z0-9]+$/.test(t)) return "Tagline must be 3–5 letters or numbers (the part after the #).";
    if (LINKED_REGIONS.indexOf(r) < 0) return "Pick a region.";
    return null;
  }
  function getLinkedAccount() {
    if (!user) return Promise.resolve(null);
    if (linkedCacheUid === user.uid && linkedCache !== undefined) return Promise.resolve(linkedCache);
    return loadSdk().then(function () {
      var ref = fb.fsMod.doc(fb.db, "users", user.uid, "linkedAccount", "profile");
      return fb.fsMod.getDoc(ref).then(function (snap) {
        linkedCacheUid = user.uid;
        linkedCache = snap.exists() ? (snap.data() || null) : null;
        return linkedCache;
      });
    }).catch(function () { return linkedCache; });
  }
  function saveLinkedAccount(gameName, tagLine, region) {
    var err = validateLinkedAccount(gameName, tagLine, region);
    if (err) return Promise.reject(new Error(err));
    if (!user) return Promise.reject(new Error("not-signed-in"));
    var g = String(gameName).trim(), t = String(tagLine).trim(), r = String(region).trim().toUpperCase();
    return loadSdk().then(function () {
      var ref = fb.fsMod.doc(fb.db, "users", user.uid, "linkedAccount", "profile");
      return fb.fsMod.getDoc(ref).then(function (snap) {
        var existing = snap.exists() ? (snap.data() || {}) : null;
        /* createdAt is preserved on update: the rules require it to stay
           equal to the stored value. updatedAt is always fresh. */
        var payload = { userId: user.uid, gameName: g, tagLine: t, region: r,
          createdAt: (existing && existing.createdAt) || fb.fsMod.serverTimestamp(),
          updatedAt: fb.fsMod.serverTimestamp() };
        return fb.fsMod.setDoc(ref, payload, { merge: true }).then(function () {
          linkedCacheUid = user.uid; linkedCache = payload;
          return payload;
        });
      });
    }).catch(function (e) {
      if (e && (e.code === "permission-denied" || e.code === "PERMISSION_DENIED")) {
        var pe = new Error("rules-not-published"); pe.code = "rules-not-published"; throw pe;
      }
      throw e;
    });
  }
  function removeLinkedAccount() {
    if (!user) return Promise.resolve();
    return loadSdk().then(function () {
      var ref = fb.fsMod.doc(fb.db, "users", user.uid, "linkedAccount", "profile");
      return fb.fsMod.deleteDoc(ref).catch(function () { /* already gone */ }).then(function () {
        linkedCacheUid = user.uid; linkedCache = null;
      });
    }).catch(function () { /* local copy is safe */ });
  }

  /* ---------- favorites sync (comps only) ---------- */
  /* Encodes hex positions in the exact Android HexUnitPlacement.encode() format:
     "UnitName@row,col@Item1,Item2,Item3" (carry first -> most items -> highest cost,
     max 10 entries, each <= 160 chars) so web-saved favorites render natively on the
     Android app's hex board AND floating overlay. */
  function buildFavoritePayload(g, uid, docId, pinnedToOverlay, includeCreateFields) {
    var placements = [];
    if (Array.isArray(g.hex)) {
      placements = g.hex.filter(function (h) { return h && h.unit; }).slice().sort(function (a, b) {
        if (!!b.carry !== !!a.carry) return b.carry ? 1 : -1;
        var bi = (b.items || []).length, ai = (a.items || []).length;
        if (bi !== ai) return bi - ai;
        return (b.cost || 3) - (a.cost || 3);
      }).slice(0, 10);
    } else if (Array.isArray(g.finalComp)) {
      placements = g.finalComp.map(function (u) {
        var b = typeof u.boardIndex === "number" ? u.boardIndex : 0;
        return {
          unit: apiNameToDisplay(u.apiName),
          row: Math.max(0, Math.min(3, Math.floor(b / 7))),
          col: Math.max(0, Math.min(6, b % 7)),
          items: [],
          carry: false,
          cost: 3
        };
      }).filter(function (h) { return h.unit; }).slice(0, 10);
    }

    var coreSeen = {};
    var coreUnits = [];
    placements.map(function (h) { return h.unit; }).concat(g.coreUnits || []).forEach(function (u) {
      var name = String(u || "").trim().slice(0, 160);
      if (name && !coreSeen[name] && coreUnits.length < 10) {
        coreSeen[name] = true;
        coreUnits.push(name);
      }
    });

    var hexPositions = placements.map(function (h) {
      var r = typeof h.row === "number" ? Math.max(0, Math.min(3, h.row)) : 0;
      var c = typeof h.col === "number" ? Math.max(0, Math.min(6, h.col)) : 0;
      var items = Array.isArray(h.items) ? h.items.filter(Boolean).join(",") : "";
      return (String(h.unit).trim() + "@" + r + "," + c + "@" + items).slice(0, 160);
    }).slice(0, 10);

    var mainName = g.carryName || (g.mainChampion ? apiNameToDisplay(g.mainChampion.apiName) : "") || coreUnits[0] || "Carry";
    var payload = {
      environment: g.env === "pbe" ? "PBE" : "LIVE",
      title: String(g.title || "Comp").trim().slice(0, 80) || "Comp",
      tier: ["S", "A", "B", "C", "X"].indexOf(g.tier) >= 0 ? g.tier : "C",
      playstyle: String(g.playstyle || g.style || "Flex").trim().slice(0, 40) || "Flex",
      carryName: String(mainName).trim().slice(0, 50) || "Carry",
      coreUnits: coreUnits,
      hexPositions: hexPositions,
      pinnedToOverlay: !!pinnedToOverlay,
      updatedAt: fb.fsMod.serverTimestamp()
    };
    if (includeCreateFields) {
      payload.userId = uid;
      payload.compId = docId;
      payload.createdAt = fb.fsMod.serverTimestamp();
    }
    return payload;
  }

  function apiNameToDisplay(apiName) {
    if (window.TFH && window.TFH.apiNameToDisplay) return window.TFH.apiNameToDisplay(apiName);
    return String(apiName || "").replace(/^DA_(\d+_)?/, "").replace(/_/g, " ");
  }

  function syncCompToCloud(compId) {
    if (!fb || !user) return Promise.resolve();
    var TFH = window.TFH;
    var g = (TFH.guides || []).find(function (x) { return x.id === compId; });
    var fav = TFH.favs.comps.indexOf(compId) >= 0;
    var docId = cloudDocIdByWebId[compId] || sanitizeDocId(compId);
    var ref = fb.fsMod.doc(fb.db, "users", user.uid, "favorites", docId);
    if (!fav) {
      delete cloudDocIdByWebId[compId];
      return fb.fsMod.deleteDoc(ref).catch(function () { /* already gone */ });
    }
    if (!g) return Promise.resolve();
    return fb.fsMod.getDoc(ref).then(function (snap) {
      if (snap.exists()) {
        // Preserve existing pinnedToOverlay state set by the Android app
        var existingPinned = !!(snap.data() && snap.data().pinnedToOverlay);
        return fb.fsMod.updateDoc(ref, buildFavoritePayload(g, user.uid, docId, existingPinned, false));
      }
      cloudDocIdByWebId[compId] = docId;
      return fb.fsMod.setDoc(ref, buildFavoritePayload(g, user.uid, docId, false, true));
    }).catch(function () { toast("Could not sync that comp — it stays saved on this device."); });
  }

  function syncOnSignIn() {
    var TFH = window.TFH;
    var colRef = fb.fsMod.collection(fb.db, "users", user.uid, "favorites");
    return fb.fsMod.getDocs(colRef).then(function (snap) {
      var matchedWebIds = {};
      var changed = false;
      // Cloud -> local: match both web-saved and app-saved comp IDs
      snap.forEach(function (d) {
        var data = d.data() || {};
        var match = findMatchingWebComp(d.id, data);
        if (match) {
          cloudDocIdByWebId[match.id] = d.id;
          matchedWebIds[match.id] = true;
          if (TFH.favs.comps.indexOf(match.id) < 0) {
            TFH.favs.comps.push(match.id);
            changed = true;
          }
        }
      });
      // Local -> cloud: upload any local comp favorite missing from the cloud.
      var uploads = TFH.favs.comps.filter(function (id) { return !matchedWebIds[id]; })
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
    if (!authResolved) {
      /* Never flash signed-out while the SDK is still restoring the
         session — show a restoring state until onAuthStateChanged fires. */
      b.textContent = "↻";
      b.classList.remove("on");
      b.title = "Restoring session…";
      return;
    }
    if (user) {
      var label = (user.displayName || "?").trim().charAt(0).toUpperCase();
      b.textContent = label;
      b.classList.add("on");
      b.title = "Signed in as " + (user.displayName || "Tactician") + " — tap for profile";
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
      '<p class="meta">Signed in — comp favorites sync with the app.</p>' +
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
    getLinkedAccount: getLinkedAccount,
    saveLinkedAccount: saveLinkedAccount,
    removeLinkedAccount: removeLinkedAccount,
    validateLinkedAccount: validateLinkedAccount,
    paintAuthBtn: paintAuthBtn,
    paintSyncCard: paintSyncCard,
    onLocalFavChange: function (kind, id) {
      if (kind !== "comps" || !user || !fb) return;
      whenDataReady().then(function () { return loadSdk(); })
        .then(function () { return syncCompToCloud(id); })
        .catch(function () { /* local copy is safe */ });
    }
  };

  // Wire the header avatar: signed in it opens the profile; signed out
  // it starts Google sign-in and then opens the profile. (Favorites live
  // on the separate star button, #favBtn — this change loses no route.)
  document.addEventListener("click", function (e) {
    if (e.target && e.target.id === "authBtn") {
      if (user) { location.hash = "#/profile"; }
      else { pendingProfileAfterSignIn = true; signIn(); }
    }
  });
  window.addEventListener("hashchange", function () { paintAuthBtn(); paintSyncCard(); });
  if (configured) { loadSdk().catch(function () { /* stays in guest mode */ }); }
  paintAuthBtn();
})();
