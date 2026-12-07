// the homepage's moving parts: pausing what's off screen, the pinned devices strip, module icons, the theme cycle, the tour and the faq
(function () {
  var still = window.matchMedia && window.matchMedia("(prefers-reduced-motion: reduce)").matches;
  var wide = window.matchMedia("(min-width: 981px)");

  function clamp(v, lo, hi) { return v < lo ? lo : v > hi ? hi : v; }

  // anything looping in a section stops while that section is off screen
  var hero = document.querySelector(".hero");
  var heroVisible = true;
  var loopers = Array.prototype.slice.call(document.querySelectorAll(".hero, .devices-pin, .modular-section, .tour-section, .faq-section, .download-section"));
  var onScreen = new Map();
  if ("IntersectionObserver" in window) {
    var visIO = new IntersectionObserver(function (entries) {
      entries.forEach(function (entry) {
        entry.target.classList.toggle("paused", !entry.isIntersecting);
        onScreen.set(entry.target, entry.isIntersecting);
        if (entry.target === hero) heroVisible = entry.isIntersecting;
      });
    }, { rootMargin: "120px 0px" });
    loopers.forEach(function (el) { visIO.observe(el); });
  }
  function visible(el) { return onScreen.has(el) ? onScreen.get(el) : true; }

  // ------------------------------------------------------------------
  // module icons and previews, straight from the module store
  // ------------------------------------------------------------------
  // the store's r2 bucket first, so page views never count against the worker; the worker itself is the fallback
  var FEED_HOSTS = ["https://cdn.mochy.fun", "https://feed.mochy.fun"];
  function fromFeed(img, path, onGone) {
    var tries = 0;
    img.addEventListener("load", function () { img.classList.add("in"); });
    img.addEventListener("error", function () {
      tries += 1;
      if (tries < FEED_HOSTS.length) img.src = FEED_HOSTS[tries] + path;
      else if (onGone) onGone();
    });
    img.src = FEED_HOSTS[0] + path;
  }
  document.querySelectorAll("[data-feed-icon]").forEach(function (img) {
    fromFeed(img, "/icons/" + img.getAttribute("data-feed-icon"));
  });
  // a module whose preview is gone from the store drops out of the row instead of leaving a blank card
  document.querySelectorAll("[data-feed-pic]").forEach(function (img) {
    fromFeed(img, "/pictures/" + img.getAttribute("data-feed-pic"), function () {
      var col = img.closest(".mod-col");
      if (col) col.hidden = true;
    });
  });

  // ------------------------------------------------------------------
  // the module row: drag it with a mouse, or step through with the arrows
  // ------------------------------------------------------------------
  var scroller = document.querySelector(".mod-scroller");
  if (scroller) {
    var arrows = Array.prototype.slice.call(document.querySelectorAll(".mod-arrow"));
    var drag = null;
    scroller.addEventListener("pointerdown", function (e) {
      if (e.pointerType !== "mouse" || e.button !== 0) return;
      drag = { x: e.clientX, left: scroller.scrollLeft, moved: false };
    });
    window.addEventListener("pointermove", function (e) {
      if (!drag) return;
      var dx = e.clientX - drag.x;
      if (!drag.moved && Math.abs(dx) < 5) return;
      if (!drag.moved) {
        drag.moved = true;
        scroller.classList.add("dragging");
      }
      scroller.scrollLeft = drag.left - dx;
    }, { passive: true });
    window.addEventListener("pointerup", function () {
      if (!drag) return;
      var moved = drag.moved;
      drag = null;
      if (!moved) return;
      // let the row settle on a card again once the drag lets go
      var left = scroller.scrollLeft;
      scroller.classList.remove("dragging");
      scroller.scrollLeft = left;
    });

    function step() {
      var col = scroller.querySelector(".mod-col:not([hidden])");
      if (!col) return 400;
      var gap = parseFloat(getComputedStyle(col.parentElement).columnGap) || 24;
      return col.offsetWidth + gap;
    }
    arrows.forEach(function (btn) {
      btn.addEventListener("click", function () {
        var dir = Number(btn.getAttribute("data-dir"));
        scroller.scrollBy({ left: dir * step() * 2, behavior: still ? "auto" : "smooth" });
      });
    });
    function syncArrows() {
      var max = scroller.scrollWidth - scroller.clientWidth - 2;
      arrows.forEach(function (btn) {
        var dir = Number(btn.getAttribute("data-dir"));
        btn.disabled = dir < 0 ? scroller.scrollLeft <= 2 : scroller.scrollLeft >= max;
      });
    }
    var arrowsQueued = false;
    scroller.addEventListener("scroll", function () {
      if (arrowsQueued) return;
      arrowsQueued = true;
      requestAnimationFrame(function () { arrowsQueued = false; syncArrows(); });
    }, { passive: true });
    window.addEventListener("resize", syncArrows, { passive: true });
    syncArrows();
  }

  // ------------------------------------------------------------------
  // built-in player themes take turns on their card
  // ------------------------------------------------------------------
  document.querySelectorAll(".mod-cycle").forEach(function (card) {
    var shots = card.querySelectorAll("img");
    var names = (card.getAttribute("data-names") || "").split(",");
    var label = card.parentElement.querySelector(".mod-theme-name");
    var section = card.closest("section");
    var index = 0;
    if (still || shots.length < 2) return;
    setInterval(function () {
      if (document.visibilityState !== "visible" || !visible(section)) return;
      shots[index].classList.remove("on");
      index = (index + 1) % shots.length;
      shots[index].classList.add("on");
      if (label && names[index]) label.textContent = names[index];
    }, 3200);
  });

  // ------------------------------------------------------------------
  // quick tour: the bottom bar switches pages, the mini player opens the player
  // ------------------------------------------------------------------
  var tour = document.querySelector(".tour-section");
  if (tour) {
    var tabs = Array.prototype.slice.call(tour.querySelectorAll(".tour-nav button"));
    var nav = tour.querySelector(".tour-nav");
    var hl = tour.querySelector(".tour-nav-hl");
    var mini = tour.querySelector(".tour-mini");
    var play = tour.querySelector(".tour-play");
    var next = tour.querySelector(".tour-next");
    var screens = Array.prototype.slice.call(tour.querySelectorAll(".tour-phone img"));
    var songs = [
      { title: "Royalty", artist: "Egzod, Maestro Chives, Neoni", cover: "assets/img/tour-cover.webp", player: "assets/img/app-player.webp" },
      { title: "you!", artist: "LANY", cover: "assets/img/tour-cover-2.webp", player: "assets/img/app-flagship.webp" }
    ];
    var song = 0;

    function show(name) {
      screens.forEach(function (img) {
        var on = img.getAttribute("data-screen") === name;
        if (on && img.dataset.src) {
          img.src = img.dataset.src;
          delete img.dataset.src;
        }
        img.classList.toggle("on", on);
      });
    }

    function placeHighlight(i) {
      if (!hl || !tabs[i]) return;
      hl.style.width = (tabs[i].offsetWidth - 8) + "px";
      hl.style.transform = "translate3d(" + (tabs[i].offsetLeft - 4) + "px, 0, 0)";
    }

    function pickTab(i) {
      tabs.forEach(function (t, j) {
        t.classList.toggle("on", i === j);
        t.setAttribute("aria-selected", i === j ? "true" : "false");
      });
      nav.classList.remove("off");
      mini.classList.remove("on");
      placeHighlight(i);
      show(tabs[i].getAttribute("data-screen"));
    }

    tabs.forEach(function (tab, i) {
      tab.addEventListener("click", function () { pickTab(i); });
    });

    function openPlayer() {
      tabs.forEach(function (t) { t.classList.remove("on"); t.setAttribute("aria-selected", "false"); });
      nav.classList.add("off");
      mini.classList.add("on");
      show("player");
    }
    mini.addEventListener("click", function (e) {
      if (e.target.closest(".tour-mini-btn")) return;
      openPlayer();
    });
    mini.addEventListener("keydown", function (e) {
      if (e.target !== mini || (e.key !== "Enter" && e.key !== " ")) return;
      e.preventDefault();
      openPlayer();
    });

    play.addEventListener("click", function () {
      var paused = mini.classList.toggle("paused-song");
      play.setAttribute("aria-label", paused ? "Play" : "Pause");
    });

    // next swaps to the other song, and the player behind it if it's open
    next.addEventListener("click", function () {
      song = (song + 1) % songs.length;
      var s = songs[song];
      mini.querySelector(".tour-mini-meta b").textContent = s.title;
      mini.querySelector(".tour-mini-meta span").textContent = s.artist;
      mini.querySelector(".tour-mini-art").src = s.cover;
      var player = tour.querySelector('.tour-phone img[data-screen="player"]');
      if (player.dataset.src) player.dataset.src = s.player;
      else player.src = s.player;
      mini.classList.remove("paused-song");
      play.setAttribute("aria-label", "Pause");
      var bar = mini.querySelector(".tour-mini-progress");
      bar.classList.remove("restart");
      void bar.offsetWidth;
      bar.classList.add("restart");
    });

    function syncHighlight() {
      var active = 0;
      tabs.forEach(function (t, i) { if (t.classList.contains("on")) active = i; });
      placeHighlight(active);
    }
    requestAnimationFrame(syncHighlight);
    window.addEventListener("resize", syncHighlight, { passive: true });
    if ("IntersectionObserver" in window) {
      new IntersectionObserver(function (entries) {
        if (entries[0].isIntersecting) requestAnimationFrame(syncHighlight);
      }).observe(tour);
    }
  }

  // ------------------------------------------------------------------
  // devices: scrolling down slides the cards sideways while the section is pinned
  // ------------------------------------------------------------------
  var rail = document.getElementById("devicesRail");
  var track = rail ? rail.querySelector(".devices-track") : null;
  var ringWrap = hero ? hero.querySelector(".ring-wrap") : null;
  var travel = 0;
  var railHeight = 0;
  var targetX = 0;
  var currentX = 0;
  var lastDrawnX = -1;
  var trackRaf = 0;

  function measureRail() {
    if (!rail || !track) return;
    if (!wide.matches || still) {
      rail.style.height = "";
      track.style.transform = "";
      travel = 0;
      railHeight = 0;
      targetX = currentX = 0;
      lastDrawnX = -1;
      return;
    }
    travel = Math.max(0, track.scrollWidth - window.innerWidth);
    railHeight = Math.round(window.innerHeight + travel * 1.05);
    rail.style.height = railHeight + "px";
  }

  // a short glide toward where the scroll says the strip should be, then the loop stops
  function glideTrack() {
    trackRaf = 0;
    if (!travel || !track) return;
    currentX += (targetX - currentX) * 0.22;
    if (Math.abs(targetX - currentX) < 0.2) currentX = targetX;
    var rx = Math.round(currentX * 10) / 10;
    if (rx !== lastDrawnX) {
      lastDrawnX = rx;
      track.style.transform = "translate3d(" + (-rx) + "px, 0, 0)";
    }
    if (currentX !== targetX) trackRaf = requestAnimationFrame(glideTrack);
  }

  var scrollQueued = false;
  function renderScroll() {
    scrollQueued = false;
    var vh = window.innerHeight;
    if (travel > 0 && rail && track) {
      var rect = rail.getBoundingClientRect();
      targetX = clamp(-rect.top / Math.max(1, railHeight - vh), 0, 1) * travel;
      if (!trackRaf) trackRaf = requestAnimationFrame(glideTrack);
    }
    if (ringWrap && heroVisible) {
      var hy = clamp(window.scrollY / Math.max(1, vh), 0, 1.2);
      ringWrap.style.transform = "translate3d(0, " + (-52 + hy * 10).toFixed(2) + "%, 0) rotate(" + (hy * 28).toFixed(2) + "deg)";
    }
  }
  function queueScroll() {
    if (scrollQueued) return;
    scrollQueued = true;
    requestAnimationFrame(renderScroll);
  }

  if (!still) {
    measureRail();
    renderScroll();
    window.addEventListener("scroll", queueScroll, { passive: true });
    window.addEventListener("resize", function () { measureRail(); queueScroll(); }, { passive: true });
    window.addEventListener("load", function () { measureRail(); queueScroll(); });
    if (wide.addEventListener) wide.addEventListener("change", function () { measureRail(); queueScroll(); });
  }

  // ------------------------------------------------------------------
  // faq: one answer open at a time
  // ------------------------------------------------------------------
  var faqItems = Array.prototype.slice.call(document.querySelectorAll(".faq-item"));
  faqItems.forEach(function (item) {
    var btn = item.querySelector(".faq-q");
    if (!btn) return;
    btn.addEventListener("click", function () {
      var willOpen = !item.classList.contains("open");
      faqItems.forEach(function (other) {
        if (other === item || !other.classList.contains("open")) return;
        other.classList.remove("open");
        var ob = other.querySelector(".faq-q");
        if (ob) ob.setAttribute("aria-expanded", "false");
      });
      item.classList.toggle("open", willOpen);
      btn.setAttribute("aria-expanded", String(willOpen));
    });
  });
})();
