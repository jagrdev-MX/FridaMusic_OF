// Live GitHub release engine for Mochy Android (realidkroo/Mochy-Music) & Mochy Desktop (ryukeicii/Mochy-Desktop).
// Links always come from API release assets (with clean fallback to official GitHub releases if rate-limited).
(function () {
  "use strict";

  var REPOS = {
    android: {
      slug: "realidkroo/Mochy-Music",
      url: "https://github.com/realidkroo/Mochy-Music",
      api: "https://api.github.com/repos/realidkroo/Mochy-Music/releases?per_page=30",
      commitsApi: "https://api.github.com/repos/realidkroo/Mochy-Music/commits/",
      cacheKey: "mochy_rel_android_v2"
    },
    desktop: {
      slug: "ryukeicii/Mochy-Desktop",
      url: "https://github.com/ryukeicii/Mochy-Desktop",
      api: "https://api.github.com/repos/ryukeicii/Mochy-Desktop/releases?per_page=30",
      commitsApi: "https://api.github.com/repos/ryukeicii/Mochy-Desktop/commits/",
      cacheKey: "mochy_rel_desktop_v2"
    }
  };

  var TTL = 60 * 60 * 1000;
  var GH_PROFILE_SRC = "(?:https?:\\/\\/)?(?:www\\.)?github\\.com\\/([A-Za-z0-9-]+)(?:\\/)?(?![A-Za-z0-9_/-])";
  function ghProfile(value) { return new RegExp("^" + GH_PROFILE_SRC + "$", "i").exec(String(value || "")); }

  function byId(id) { return document.getElementById(id); }
  function text(id, value) { var n = byId(id); if (n) n.textContent = value == null ? "" : String(value); }
  function show(id, on) { var n = byId(id); if (n) n.hidden = !on; }

  // ------------------------------------------------------------------
  // CACHE & GITHUB API FETCHING (resilient to private mode & rate limits)
  // ------------------------------------------------------------------
  function cacheRead(key) {
    try {
      var raw = localStorage.getItem(key);
      var box = raw ? JSON.parse(raw) : null;
      return box && Array.isArray(box.data) ? box : null;
    } catch (e) { return null; }
  }
  function cacheWrite(key, data) {
    try { localStorage.setItem(key, JSON.stringify({ ts: Date.now(), data: data })); } catch (e) {}
  }
  function fetchPage(repoKey, page) {
    var cfg = REPOS[repoKey];
    var url = cfg.api + (page > 1 ? "&page=" + page : "");
    return fetch(url, { headers: { Accept: "application/vnd.github+json" } }).then(function (res) {
      if (!res.ok) throw new Error("HTTP " + res.status);
      return res.json();
    });
  }
  function loadReleases(repoKey) {
    var cfg = REPOS[repoKey];
    var cached = cacheRead(cfg.cacheKey);
    if (cached && Date.now() - cached.ts < TTL) return Promise.resolve(cached.data);
    return fetchPage(repoKey, 1).then(function (data) {
      if (Array.isArray(data)) cacheWrite(cfg.cacheKey, data);
      return Array.isArray(data) ? data : (cached ? cached.data : null);
    }).catch(function () {
      return cached ? cached.data : null;
    });
  }

  // ------------------------------------------------------------------
  // FORMATTERS & RELEASE HELPERS
  // ------------------------------------------------------------------
  function version(r) {
    return String((r && r.tag_name) || "").replace(/^(mochy|musicfy)-/i, "");
  }
  function isNightly(r) {
    return !!(r && !r.draft && r.prerelease && /nightly/i.test(String(r.name || "") + " " + String(r.tag_name || "")));
  }
  function isMusicfy(r) {
    return /musicfy/i.test(String((r && r.name) || "") + " " + String((r && r.tag_name) || ""));
  }
  function isPre(r) {
    return !!(r && r.prerelease && !isNightly(r));
  }
  function preLabel(r) {
    var m = String((r && r.name) || "").match(/\b(rc|beta|alpha)\s*\d*/i);
    return m ? m[0].replace(/\s+/g, "").toUpperCase() : "Pre-release";
  }
  function stableList(list) {
    return (list || []).filter(function (r) { return r && !r.draft && !isNightly(r); });
  }
  function latestStable(list) {
    var st = stableList(list);
    return st.filter(function (r) { return !isPre(r); })[0] || st[0] || null;
  }
  function latestNightly(list) {
    return (list || []).filter(isNightly)[0] || null;
  }
  function sizeOf(a) {
    return a && typeof a.size === "number" ? (a.size / 1048576).toFixed(1) + " MB" : "";
  }
  function dateOf(value) {
    var d = new Date(value);
    if (isNaN(d.getTime())) return "";
    return d.toLocaleDateString("en-GB", { day: "2-digit", month: "short", year: "numeric" });
  }
  function compact(n) {
    if (n >= 1e6) return (n / 1e6).toFixed(1).replace(/\.0$/, "") + "M";
    if (n >= 1e4) return Math.round(n / 1e3) + "k";
    if (n >= 1e3) return (n / 1e3).toFixed(1).replace(/\.0$/, "") + "k";
    return String(n);
  }
  function slug(tag) {
    return String(tag || "release").replace(/[^a-z0-9]+/gi, "-").replace(/^-|-$/g, "");
  }
  function apks(r) {
    return ((r && r.assets) || []).filter(function (a) {
      return a && /\.apk$/i.test(String(a.name || "")) && a.browser_download_url;
    });
  }
  function pickApk(r, kind) {
    var found = apks(r).filter(function (a) { return new RegExp(kind, "i").test(String(a.name)); });
    if (!found.length) return null;
    var foss = found.filter(function (a) { return /foss/i.test(String(a.name)); });
    return foss[0] || found[0];
  }
  function desktopAssets(r) {
    return ((r && r.assets) || []).filter(function (a) {
      return a && a.browser_download_url && !/\.apk$/i.test(String(a.name || ""));
    });
  }
  function totalAndroidDownloads(list) {
    return (list || []).reduce(function (sum, r) {
      return sum + apks(r).reduce(function (n, a) { return n + Number(a.download_count || 0); }, 0);
    }, 0);
  }
  function totalDesktopDownloads(list) {
    return (list || []).reduce(function (sum, r) {
      return sum + ((r && r.assets) || []).reduce(function (n, a) { return n + Number(a.download_count || 0); }, 0);
    }, 0);
  }
  function commitRef(r) { return String((r && r.target_commitish) || ""); }
  function commitOf(r) {
    var ref = commitRef(r);
    return /^[0-9a-f]{7,40}$/i.test(ref) ? ref.slice(0, 7) : "";
  }
  function stripMd(raw) {
    return String(raw || "").replace(/<[^>]+>/g, " ").replace(/^#{1,6}\s*/gm, "")
      .replace(/[*_`>]/g, "").replace(/\[([^\]]+)\]\([^)]+\)/g, "$1").replace(/\s+/g, " ").trim()
      .replace(new RegExp(GH_PROFILE_SRC, "gi"), "@$1");
  }
  function linkMentions(html) {
    return html.split(/(<code\b[^>]*>[\s\S]*?<\/code>|<pre\b[^>]*>[\s\S]*?<\/pre>|<a\b[^>]*>[\s\S]*?<\/a>)/gi).map(function (part) {
      if (/^<(code|pre|a)\b/i.test(part)) return part;
      return part.split(/(<[^>]+>)/).map(function (bit) {
        if (bit.charAt(0) === "<") return bit;
        return bit.replace(/(^|[^\w@./-])(@[A-Za-z0-9](?:[A-Za-z0-9-]{0,37}[A-Za-z0-9])?)/g, function (_, before, mention) {
          return before + '<a class="rel-user" href="https://github.com/' + mention.slice(1) + '" target="_blank" rel="noopener noreferrer">' + mention + "</a>";
        });
      }).join("");
    }).join("");
  }
  function renderMarkdown(raw, node) {
    if (!node) return;
    node.textContent = "";
    if (window.marked && window.DOMPurify) {
      var html = "";
      try { html = window.marked.parse(String(raw || "")); } catch (e) {}
      node.innerHTML = linkMentions(window.DOMPurify.sanitize(html));
      Array.prototype.forEach.call(node.querySelectorAll("a"), function (a) {
        a.setAttribute("target", "_blank");
        a.setAttribute("rel", "noopener noreferrer");
        var m = ghProfile(a.getAttribute("href"));
        if (m && ghProfile(a.textContent)) {
          a.textContent = "@" + m[1];
          a.className = "rel-user";
          a.setAttribute("title", "GitHub: @" + m[1]);
        }
      });
    } else {
      node.style.whiteSpace = "pre-wrap";
      node.textContent = stripMd(raw);
    }
  }
  function makeChip(label, href, extraClass) {
    var a = document.createElement("a");
    a.className = "rel-chip press" + (extraClass ? " " + extraClass : "");
    a.textContent = label;
    a.href = href;
    return a;
  }

  // ------------------------------------------------------------------
  // 1. HOMEPAGE: Live Android + Desktop version & download counts
  // ------------------------------------------------------------------
  function initHome() {
    Promise.all([loadReleases("android"), loadReleases("desktop")]).then(function (pair) {
      var androidList = pair[0];
      var desktopList = pair[1];
      var totalCombined = 0;

      if (androidList && androidList.length) {
        var ar = latestStable(androidList);
        var aCount = totalAndroidDownloads(androidList);
        totalCombined += aCount;
        if (ar) text("homeAndroidVer", version(ar) + " Beta");
        text("homeAndroidCount", compact(aCount) + "+ Downloads");
      } else {
        text("homeAndroidVer", "Latest Beta");
        text("homeAndroidCount", "Open source on GitHub");
      }

      if (desktopList && desktopList.length) {
        var dr = latestStable(desktopList);
        var dCount = totalDesktopDownloads(desktopList);
        totalCombined += dCount;
        if (dr) text("homeDesktopVer", version(dr) + " Alpha");
        text("homeDesktopCount", compact(dCount) + " Downloads");
      } else {
        text("homeDesktopVer", "Latest Alpha");
        text("homeDesktopCount", "Open source on GitHub");
      }

      if (totalCombined > 0) {
        text("heroTotalCount", compact(totalCombined) + "+");
        show("heroTotal", true);
      }
    });
  }

  // ------------------------------------------------------------------
  // 2. ANDROID DOWNLOAD PAGE (Front-page style)
  // ------------------------------------------------------------------
  function initAndroidDownload() {
    var state = { channel: "stable", selected: "arm64", list: [], page: 1, commits: {}, loaded: false };
    var stableTab = byId("channelStable");
    var nightlyTab = byId("channelNightly");
    var seg = document.querySelector(".rel-segmented");

    function currentRelease() {
      return state.channel === "nightly" ? latestNightly(state.list) : latestStable(state.list);
    }

    function resolveCommit(r) {
      var ref = commitRef(r);
      if (!ref || state.commits[ref] || commitOf(r)) return;
      state.commits[ref] = "";
      fetch(REPOS.android.commitsApi + encodeURIComponent(ref), { headers: { Accept: "application/vnd.github+json" } })
        .then(function (res) { if (!res.ok) throw new Error("HTTP " + res.status); return res.json(); })
        .then(function (data) {
          var sha = String((data && data.sha) || "");
          if (/^[0-9a-f]{7,40}$/i.test(sha)) {
            state.commits[ref] = sha.slice(0, 7);
            if (state.channel === "nightly" && currentRelease() === r) {
              text("dlStatVer", "#" + state.commits[ref]);
            }
          }
        }).catch(function () {});
    }

    function updatePrimary(r) {
      var a = r ? pickApk(r, state.selected) : null;
      var label = state.selected === "arm64" ? "arm64" : "Universal";
      var btn = byId("downloadBtn");
      var btnText = byId("downloadBtnLabel");
      if (btn) btn.href = a ? a.browser_download_url : ((r && r.html_url) || (REPOS.android.url + "/releases/latest"));
      if (btnText) btnText.textContent = a ? ("Download " + label + " APK") : "Open GitHub Releases";
      text("selectedMeta", a ? (a.name + " · " + sizeOf(a)) : "Direct official GitHub release");

      ["arm64", "universal"].forEach(function (kind) {
        var card = byId("variant-" + kind);
        var asset = r ? pickApk(r, kind) : null;
        if (card) {
          var on = state.selected === kind;
          card.classList.toggle("picked", on);
          card.setAttribute("aria-pressed", on ? "true" : "false");
        }
        text("file-" + kind, asset ? asset.name : "Official GitHub APK");
        text("meta-" + kind, asset ? (sizeOf(asset) + " · " + Number(asset.download_count || 0).toLocaleString("en-GB") + " downloads") : "See GitHub releases");
        var direct = byId("direct-" + kind);
        if (direct) direct.href = asset ? asset.browser_download_url : ((r && r.html_url) || (REPOS.android.url + "/releases/latest"));
      });
    }

    function buildOlderRow(r) {
      var row = document.createElement("div");
      row.className = "rel-row";
      var id = document.createElement("div");
      id.className = "rel-row-id";
      var v = document.createElement("span");
      v.className = "rel-ver" + (isMusicfy(r) ? " dim" : "");
      v.textContent = version(r);
      id.appendChild(v);
      var d = document.createElement("span");
      d.className = "rel-sub";
      d.textContent = dateOf(r.published_at);
      id.appendChild(d);
      if (isPre(r)) {
        var b = document.createElement("span");
        b.className = "rel-badge pre";
        b.textContent = preLabel(r);
        id.appendChild(b);
      } else if (isMusicfy(r)) {
        var mb = document.createElement("span");
        mb.className = "rel-badge quiet";
        mb.textContent = "Musicfy";
        id.appendChild(mb);
      }
      var actions = document.createElement("div");
      actions.className = "rel-row-actions";
      actions.appendChild(makeChip("Notes", "changelog.html#" + slug(r.tag_name), "notes"));
      var arm = pickApk(r, "arm64");
      var uni = pickApk(r, "universal");
      if (arm) actions.appendChild(makeChip("arm64", arm.browser_download_url, "apk"));
      if (uni) actions.appendChild(makeChip("Universal", uni.browser_download_url, "apk"));
      if (!arm && !uni) actions.appendChild(makeChip("GitHub", r.html_url || REPOS.android.url + "/releases"));
      row.appendChild(id);
      row.appendChild(actions);
      return row;
    }

    function render(data, loaded) {
      state.list = data || [];
      var st = stableList(state.list);
      var r = currentRelease();
      var nightlyOn = state.channel === "nightly";

      var eyebrow = byId("dlEyebrow");
      if (eyebrow) eyebrow.className = "dl-eyebrow" + (nightlyOn ? " nightly" : "");
      text("dlEyebrowText", nightlyOn ? "Android · Nightly Channel" : "Android 8.0+ · TV Bundled");
      text("dlTitle", nightlyOn ? "Mochy Nightly" : "Mochy for Android");
      text("dlIntro", nightlyOn
        ? "Fresh builds straight from the main branch. Try upcoming features early — expect rough edges and back up your library first."
        : "Free, open-source music player for Android & Android TV. Pick arm64 for almost any modern phone, or Universal for any device.");

      if (r) {
        show("dlFallbackNote", false);
        if (nightlyOn) {
          var sha = state.commits[commitRef(r)] || commitOf(r) || "main";
          text("dlStatVer", "#" + sha);
          text("dlStatDate", dateOf(r.published_at || (r.assets && r.assets[0] && r.assets[0].updated_at)));
          resolveCommit(r);
        } else {
          text("dlStatVer", version(r));
          text("dlStatDate", dateOf(r.published_at));
        }
        var total = totalAndroidDownloads(state.list);
        text("dlStatTotal", total ? total.toLocaleString("en-GB") : "—");
        text("dlTotal", total.toLocaleString("en-GB") + " downloads across " + state.list.length + " releases loaded");

        var pre = nightlyOn ? null : st.filter(isPre)[0];
        var preBanner = byId("dlPre");
        if (preBanner) {
          preBanner.hidden = !(pre && st.indexOf(pre) < st.indexOf(r));
          if (pre) {
            text("dlPreText", preLabel(pre) + " " + version(pre) + " is available for early testing.");
            var pl = byId("dlPreLink");
            if (pl) pl.href = pre.html_url || REPOS.android.url + "/releases";
          }
        }
      } else {
        text("dlStatVer", nightlyOn ? "Nightly" : "Latest");
        text("dlStatDate", loaded ? "GitHub" : "Loading…");
        text("dlStatTotal", loaded ? "See GitHub" : "Loading…");
        text("dlTotal", loaded ? "Live stats temporarily unavailable — download directly on GitHub" : "Loading releases…");
        show("dlFallbackNote", !!loaded);
      }

      show("nightlyOnly", nightlyOn);
      updatePrimary(r);

      var older = byId("olderList");
      if (older) {
        older.textContent = "";
        var rest = st.filter(function (item) { return item !== r; });
        rest.forEach(function (item) { older.appendChild(buildOlderRow(item)); });
        show("olderSection", rest.length > 0);
        show("moreVersions", st.length >= 25);
      }
    }

    function pickChannel(ch) {
      if (ch === state.channel) return;
      state.channel = ch;
      if (seg) seg.setAttribute("data-channel", ch);
      if (stableTab) stableTab.setAttribute("aria-pressed", ch === "stable" ? "true" : "false");
      if (nightlyTab) nightlyTab.setAttribute("aria-pressed", ch === "nightly" ? "true" : "false");
      render(state.list, state.loaded);
    }

    if (stableTab) stableTab.addEventListener("click", function () { pickChannel("stable"); });
    if (nightlyTab) nightlyTab.addEventListener("click", function () { pickChannel("nightly"); });

    ["arm64", "universal"].forEach(function (kind) {
      var card = byId("variant-" + kind);
      if (card) {
        card.addEventListener("click", function (e) {
          if (e.target.closest("a")) return;
          state.selected = kind;
          updatePrimary(currentRelease());
        });
      }
    });

    var more = byId("moreVersions");
    if (more) {
      more.addEventListener("click", function () {
        var next = state.page + 1;
        fetchPage("android", next).then(function (data) {
          var list = stableList(data);
          var older = byId("olderList");
          list.forEach(function (item) { if (older) older.appendChild(buildOlderRow(item)); });
          state.list = state.list.concat(data || []);
          state.page = next;
          if (!list.length || list.length < 25) show("moreVersions", false);
          text("dlTotal", totalAndroidDownloads(state.list).toLocaleString("en-GB") + " downloads across " + state.list.length + " releases loaded");
        }).catch(function () { show("moreVersions", false); });
      });
    }

    if (/[?&]channel=nightly/.test(location.search)) {
      state.channel = "nightly";
      if (seg) seg.setAttribute("data-channel", "nightly");
      if (stableTab) stableTab.setAttribute("aria-pressed", "false");
      if (nightlyTab) nightlyTab.setAttribute("aria-pressed", "true");
    }

    // Paint initial cards immediately before network resolves (0ms LCP!)
    render([], false);
    loadReleases("android").then(function (data) { state.loaded = true; render(data || [], true); });
  }

  // ------------------------------------------------------------------
  // 3. DESKTOP DOWNLOAD PAGE (ryukeicii/Mochy-Desktop — OS auto-detect!)
  // ------------------------------------------------------------------
  function detectDesktopOS() {
    var ua = (navigator.userAgent || "").toLowerCase();
    var plat = ((navigator.userAgentData && navigator.userAgentData.platform) || navigator.platform || "").toLowerCase();
    if (/mac|darwin/.test(plat) || /macintosh|mac os/.test(ua)) return "macos";
    if (/win/.test(plat) || /windows/.test(ua)) return "windows";
    if (/linux|x11|cros/.test(plat) || /linux/.test(ua)) return "linux";
    return "macos";
  }

  function matchAsset(assets, regex) {
    for (var i = 0; i < assets.length; i++) {
      if (regex.test(String(assets[i].name || ""))) return assets[i];
    }
    return null;
  }

  function buildDesktopCatalog(r) {
    var assets = desktopAssets(r);
    return {
      macos: {
        label: "macOS",
        ffmpeg: "brew install ffmpeg",
        tipTitle: "Opening on macOS (Gatekeeper)",
        tipBody: "Mochy Desktop isn't notarized with Apple yet. After dragging Mochy into Applications, if macOS blocks opening it, go to System Settings → Privacy & Security and click Open Anyway. You only need to do this once.",
        packages: [
          {
            id: "mac-arm64",
            name: "Apple Silicon",
            badge: "Recommended",
            blurb: "For Macs with M1, M2, M3, M4 or newer chips. Open the .dmg and drag Mochy into Applications.",
            primary: matchAsset(assets, /arm64\.dmg$/i),
            altLabel: "Portable .zip",
            alt: matchAsset(assets, /macos-arm64\.zip$/i)
          },
          {
            id: "mac-universal",
            name: "Universal Mac",
            badge: "",
            blurb: "Runs natively on both Apple Silicon and Intel Macs in one bundle.",
            primary: matchAsset(assets, /universal\.dmg$/i),
            altLabel: "Portable .zip",
            alt: matchAsset(assets, /macos-universal\.zip$/i)
          },
          {
            id: "mac-x64",
            name: "Intel Mac",
            badge: "",
            blurb: "For older Intel-based Macs (x86_64).",
            primary: matchAsset(assets, /x86_64\.dmg$/i),
            altLabel: "Portable .zip",
            alt: matchAsset(assets, /macos-x86_64\.zip$/i)
          }
        ]
      },
      windows: {
        label: "Windows",
        ffmpeg: "winget install ffmpeg",
        tipTitle: "Windows SmartScreen notice",
        tipBody: "Because Mochy is open source and not signed with a paid certificate yet, Windows SmartScreen may show a blue prompt. Click More info, then Run anyway. Mochy checks for updates automatically inside the app.",
        packages: [
          {
            id: "win-64",
            name: "Windows 64-bit",
            badge: "Recommended",
            blurb: "Installer for Windows 10 and 11 (x64). Checks for updates automatically.",
            primary: matchAsset(assets, /win64\.exe$/i),
            altLabel: "Portable .zip",
            alt: matchAsset(assets, /windows-x64\.zip$/i)
          },
          {
            id: "win-32",
            name: "Windows 32-bit",
            badge: "",
            blurb: "For older 32-bit Windows PCs (x86).",
            primary: matchAsset(assets, /win32\.exe$/i),
            altLabel: "Portable .zip",
            alt: matchAsset(assets, /windows-x86\.zip$/i)
          }
        ]
      },
      linux: {
        label: "Linux",
        ffmpeg: "sudo apt install ffmpeg",
        tipTitle: "Linux & Vulkan note",
        tipBody: "Mochy draws with Vulkan, so make sure your Vulkan driver is installed (mesa-vulkan-drivers or NVIDIA driver). If Wayland acts up on your compositor, launch with WAYLAND_DISPLAY= mochy to compare under XWayland.",
        packages: [
          {
            id: "lin-deb",
            name: "Debian / Ubuntu",
            badge: "Recommended",
            blurb: "Package for Debian, Ubuntu, Linux Mint, and Pop!_OS (amd64 .deb).",
            primary: matchAsset(assets, /\.deb$/i)
          },
          {
            id: "lin-rpm",
            name: "Fedora / RPM",
            badge: "",
            blurb: "Package for Fedora, Nobara, and RPM-based distros (x86_64 .rpm).",
            primary: matchAsset(assets, /\.rpm$/i)
          },
          {
            id: "lin-arch",
            name: "Arch Linux",
            badge: "",
            blurb: "Pacman package for Arch, EndeavourOS, Manjaro, and CachyOS (.pkg.tar.zst).",
            primary: matchAsset(assets, /\.pkg\.tar\.zst$/i)
          },
          {
            id: "lin-tar",
            name: "Generic Linux x64",
            badge: "",
            blurb: "Prebuilt tarball (.tar.gz) for any other x64 distro — unpack into ~/.local/bin.",
            primary: matchAsset(assets, /linux.*\.tar\.gz$/i)
          }
        ]
      }
    };
  }

  function initDesktopDownload() {
    var detected = detectDesktopOS();
    var state = { os: detected, selectedIdx: 0, list: [] };
    var tabs = Array.prototype.slice.call(document.querySelectorAll(".os-tab"));

    function renderOS() {
      var r = latestStable(state.list);
      var catalog = buildDesktopCatalog(r);
      var info = catalog[state.os] || catalog.macos;
      var pkgs = info.packages;
      if (state.selectedIdx >= pkgs.length) state.selectedIdx = 0;

      tabs.forEach(function (t) {
        var on = t.dataset.os === state.os;
        t.setAttribute("aria-selected", on ? "true" : "false");
      });

      var picked = pkgs[state.selectedIdx] || pkgs[0];
      var asset = picked && picked.primary;
      var fallbackUrl = (r && r.html_url) || (REPOS.desktop.url + "/releases/latest");

      var btn = byId("deskDownloadBtn");
      var btnLabel = byId("deskDownloadLabel");
      if (btn) btn.href = asset ? asset.browser_download_url : fallbackUrl;
      if (btnLabel) {
        btnLabel.textContent = asset
          ? ("Download for " + picked.name)
          : ("Download on GitHub (" + info.label + ")");
      }
      text("deskSelectedMeta", asset
        ? (asset.name + " · " + sizeOf(asset) + (asset.download_count ? (" · " + Number(asset.download_count).toLocaleString("en-GB") + " downloads") : ""))
        : ("Official " + info.label + " builds on GitHub Releases"));

      // Render package cards for selected OS
      var grid = byId("deskPkgGrid");
      if (grid) {
        grid.textContent = "";
        pkgs.forEach(function (pkg, idx) {
          var card = document.createElement("div");
          card.className = "pkg-card press" + (idx === state.selectedIdx ? " picked" : "");
          card.setAttribute("role", "button");
          card.setAttribute("tabindex", "0");
          card.setAttribute("aria-pressed", idx === state.selectedIdx ? "true" : "false");

          var top = document.createElement("div");
          top.className = "pkg-top";
          var name = document.createElement("span");
          name.className = "pkg-name";
          name.textContent = pkg.name;
          top.appendChild(name);
          if (pkg.badge) {
            var b = document.createElement("span");
            b.className = "rel-badge";
            b.textContent = pkg.badge;
            top.appendChild(b);
          }

          var blurb = document.createElement("p");
          blurb.className = "pkg-blurb";
          blurb.textContent = pkg.blurb;

          var meta = document.createElement("div");
          meta.className = "pkg-meta";
          var file = document.createElement("span");
          file.className = "pkg-file";
          file.textContent = pkg.primary ? pkg.primary.name : "Available on GitHub Releases";
          var sub = document.createElement("span");
          sub.className = "pkg-sub";
          sub.textContent = pkg.primary
            ? (sizeOf(pkg.primary) + " · " + Number(pkg.primary.download_count || 0).toLocaleString("en-GB") + " downloads")
            : "Click to open latest release";
          meta.appendChild(file);
          meta.appendChild(sub);

          var foot = document.createElement("div");
          foot.className = "pkg-foot";
          var dl = document.createElement("a");
          dl.className = "pkg-dl-link press";
          dl.href = pkg.primary ? pkg.primary.browser_download_url : fallbackUrl;
          dl.textContent = pkg.primary ? "Download" : "View release";
          foot.appendChild(dl);

          if (pkg.alt) {
            var alt = document.createElement("a");
            alt.className = "pkg-alt-link";
            alt.href = pkg.alt.browser_download_url;
            alt.textContent = pkg.altLabel + " (" + sizeOf(pkg.alt) + ")";
            foot.appendChild(alt);
          }

          card.appendChild(top);
          card.appendChild(blurb);
          card.appendChild(meta);
          card.appendChild(foot);

          function pickThis(e) {
            if (e.target && e.target.closest("a")) return;
            state.selectedIdx = idx;
            renderOS();
          }
          card.addEventListener("click", pickThis);
          card.addEventListener("keydown", function (e) {
            if (e.key === "Enter" || e.key === " ") { e.preventDefault(); pickThis(e); }
          });

          grid.appendChild(card);
        });
      }

      // OS-specific install notes & ffmpeg command
      text("deskTipTitle", info.tipTitle);
      text("deskTipBody", info.tipBody);
      text("deskFfmpegCmd", info.ffmpeg);
    }

    function buildOlderDesktopRow(r) {
      var row = document.createElement("div");
      row.className = "rel-row";
      var id = document.createElement("div");
      id.className = "rel-row-id";
      var v = document.createElement("span");
      v.className = "rel-ver";
      v.textContent = version(r);
      id.appendChild(v);
      var d = document.createElement("span");
      d.className = "rel-sub";
      d.textContent = dateOf(r.published_at);
      id.appendChild(d);

      var actions = document.createElement("div");
      actions.className = "rel-row-actions";
      actions.appendChild(makeChip("Notes", "changelog.html?platform=desktop#" + slug(r.tag_name), "notes"));
      var assets = desktopAssets(r);
      var mac = matchAsset(assets, /arm64\.dmg$/i) || matchAsset(assets, /universal\.dmg$/i);
      var win = matchAsset(assets, /win64\.exe$/i);
      var deb = matchAsset(assets, /\.deb$/i);
      if (mac) actions.appendChild(makeChip("macOS", mac.browser_download_url, "apk"));
      if (win) actions.appendChild(makeChip("Windows", win.browser_download_url, "apk"));
      if (deb) actions.appendChild(makeChip(".deb", deb.browser_download_url, "apk"));
      actions.appendChild(makeChip("All files", r.html_url || REPOS.desktop.url + "/releases"));

      row.appendChild(id);
      row.appendChild(actions);
      return row;
    }

    tabs.forEach(function (tab) {
      tab.addEventListener("click", function () {
        state.os = tab.dataset.os || "macos";
        state.selectedIdx = 0;
        renderOS();
      });
    });

    // Copy ffmpeg command button
    var copyBtn = byId("deskFfmpegCopy");
    if (copyBtn) {
      copyBtn.addEventListener("click", function () {
        var cmd = byId("deskFfmpegCmd");
        if (!cmd || !navigator.clipboard) return;
        navigator.clipboard.writeText(cmd.textContent || "").then(function () {
          copyBtn.textContent = "Copied!";
          setTimeout(function () { copyBtn.textContent = "Copy"; }, 1400);
        }).catch(function () {});
      });
    }

    // Paint OS-detected cards immediately on DOMContentLoaded (0ms LCP!)
    text("deskStatVer", "Latest Alpha");
    text("deskStatDate", "GitHub");
    text("deskStatTotal", "Loading…");
    renderOS();

    loadReleases("desktop").then(function (data) {
      state.list = data || [];
      var r = latestStable(state.list);
      if (r) {
        text("deskStatVer", version(r) + " Alpha");
        text("deskStatDate", dateOf(r.published_at));
        var total = totalDesktopDownloads(state.list);
        text("deskStatTotal", total.toLocaleString("en-GB"));
        text("deskTotal", total.toLocaleString("en-GB") + " downloads across " + state.list.length + " Desktop releases");
      } else {
        text("deskStatVer", "Latest Alpha");
        text("deskStatDate", "GitHub");
        text("deskStatTotal", "See GitHub");
        text("deskTotal", "Download all Desktop releases directly from GitHub");
      }

      renderOS();

      var older = byId("deskOlderList");
      var list = stableList(state.list).filter(function (item) { return item !== r; });
      if (older) {
        older.textContent = "";
        list.forEach(function (item) { older.appendChild(buildOlderDesktopRow(item)); });
        show("deskOlderSection", list.length > 0);
      }
    });
  }

  // ------------------------------------------------------------------
  // 4. CHANGELOG PAGE (Supports BOTH Android & Desktop!)
  // ------------------------------------------------------------------
  function initChangelog() {
    var listNode = byId("changeList");
    var moreBtn = byId("moreChanges");
    var ghLink = byId("changeGhLink");
    var platBtns = Array.prototype.slice.call(document.querySelectorAll("[data-changelog-platform]"));
    var state = {
      platform: /[?&]platform=desktop/i.test(location.search) ? "desktop" : "android",
      page: 1
    };

    function clampBody(body, holder) {
      if (body.scrollHeight <= 240) return;
      body.classList.add("clamped");
      var btn = document.createElement("button");
      btn.type = "button";
      btn.className = "rel-show-all";
      btn.textContent = "Show full notes";
      btn.addEventListener("click", function () {
        body.classList.remove("clamped");
        if (btn.parentNode) btn.parentNode.removeChild(btn);
      });
      holder.appendChild(btn);
    }

    function buildEntry(r, first) {
      var art = document.createElement("article");
      art.id = slug(r.tag_name);

      var when = document.createElement("div");
      when.className = "rel-when";
      var head = document.createElement("div");
      head.className = "rel-when-head";
      var v = document.createElement("div");
      v.className = "rel-ver" + (isMusicfy(r) ? " dim" : "");
      v.textContent = version(r);
      head.appendChild(v);
      if (first) {
        var latest = document.createElement("span");
        latest.className = "rel-status";
        latest.textContent = "latest";
        head.appendChild(latest);
      } else if (isPre(r)) {
        var pre = document.createElement("span");
        pre.className = "rel-badge pre";
        pre.textContent = preLabel(r);
        head.appendChild(pre);
      }
      when.appendChild(head);
      var d = document.createElement("span");
      d.className = "rel-sub";
      d.textContent = dateOf(r.published_at);
      when.appendChild(d);

      var col = document.createElement("div");
      col.className = "rel-body-col";
      var card = document.createElement("div");
      card.className = "rel-note-card";
      var body = document.createElement("div");
      body.className = "rel-body";
      renderMarkdown(r.body, body);
      card.appendChild(body);
      clampBody(body, card);

      var chips = document.createElement("div");
      chips.className = "rel-body-chips";
      if (state.platform === "android") {
        var arm = pickApk(r, "arm64");
        var uni = pickApk(r, "universal");
        if (arm) chips.appendChild(makeChip("arm64 APK", arm.browser_download_url, "apk"));
        if (uni) chips.appendChild(makeChip("Universal APK", uni.browser_download_url, "apk"));
      } else {
        var assets = desktopAssets(r);
        var mac = matchAsset(assets, /arm64\.dmg$/i);
        var win = matchAsset(assets, /win64\.exe$/i);
        var deb = matchAsset(assets, /\.deb$/i);
        if (mac) chips.appendChild(makeChip("macOS arm64", mac.browser_download_url, "apk"));
        if (win) chips.appendChild(makeChip("Windows x64", win.browser_download_url, "apk"));
        if (deb) chips.appendChild(makeChip("Linux .deb", deb.browser_download_url, "apk"));
      }
      chips.appendChild(makeChip("View on GitHub", r.html_url || REPOS[state.platform].url + "/releases"));
      card.appendChild(chips);
      col.appendChild(card);

      art.appendChild(when);
      art.appendChild(col);
      return art;
    }

    function loadPlatform(plat) {
      state.platform = plat;
      state.page = 1;
      platBtns.forEach(function (b) { b.classList.toggle("active", b.dataset.changelogPlatform === plat); });
      if (ghLink) ghLink.href = REPOS[plat].url + "/releases";
      if (listNode) listNode.textContent = "";
      show("changeSkeleton", true);
      show("changeError", false);
      show("moreChanges", false);

      loadReleases(plat).then(function (data) {
        show("changeSkeleton", false);
        var list = stableList(data);
        if (!list.length) { show("changeError", true); return; }
        var newest = latestStable(data);
        list.forEach(function (r) { if (listNode) listNode.appendChild(buildEntry(r, r === newest)); });
        show("moreChanges", list.length >= 25);
        if (location.hash) {
          var target = byId(location.hash.slice(1));
          if (target) target.scrollIntoView({ behavior: "smooth" });
        }
      });
    }

    platBtns.forEach(function (btn) {
      btn.addEventListener("click", function () { loadPlatform(btn.dataset.changelogPlatform); });
    });

    if (moreBtn) {
      moreBtn.addEventListener("click", function () {
        var next = state.page + 1;
        fetchPage(state.platform, next).then(function (data) {
          var list = stableList(data);
          list.forEach(function (r) { if (listNode) listNode.appendChild(buildEntry(r, false)); });
          state.page = next;
          if (list.length < 25) show("moreChanges", false);
        }).catch(function () { show("moreChanges", false); });
      });
    }

    loadPlatform(state.platform);
  }

  document.addEventListener("DOMContentLoaded", function () {
    var page = document.body.dataset.page;
    if (page === "home") initHome();
    else if (page === "download") initAndroidDownload();
    else if (page === "download-desktop") initDesktopDownload();
    else if (page === "changelog") initChangelog();
  });
})();
