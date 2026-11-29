// Mochy Music homepage animations: GPU-only mascot rig (blinking, eye gaze, hand motion, hair breeze),
// scroll-pinned horizontal Devices showcase, offscreen animation pausing, and FAQ accordion.
(function () {
  var still = window.matchMedia && window.matchMedia("(prefers-reduced-motion: reduce)").matches;
  var wide = window.matchMedia("(min-width: 981px)");
  var finePointer = window.matchMedia && window.matchMedia("(hover: hover) and (pointer: fine)").matches;

  function clamp(v, lo, hi) { return v < lo ? lo : v > hi ? hi : v; }

  // ------------------------------------------------------------------
  // 1. OFFSCREEN ANIMATION PAUSING (Hero & Download mascot)
  // ------------------------------------------------------------------
  var hero = document.querySelector(".hero");
  var dlSec = document.querySelector(".download-section");
  var heroVisible = true;

  if ("IntersectionObserver" in window) {
    var visIO = new IntersectionObserver(function (entries) {
      entries.forEach(function (entry) {
        entry.target.classList.toggle("paused", !entry.isIntersecting);
        if (entry.target === hero) heroVisible = entry.isIntersecting;
      });
    }, { rootMargin: "120px 0px 120px 0px", threshold: 0.01 });
    if (hero) visIO.observe(hero);
    if (dlSec) visIO.observe(dlSec);
  }

  // ------------------------------------------------------------------
  // 2. ONE-SHOT SCROLL REVEALS
  // ------------------------------------------------------------------
  var reveals = document.querySelectorAll(".reveal");
  if (still || !("IntersectionObserver" in window)) {
    reveals.forEach(function (el) { el.classList.add("in"); });
  } else {
    var revealIO = new IntersectionObserver(function (entries) {
      entries.forEach(function (entry) {
        if (!entry.isIntersecting) return;
        entry.target.classList.add("in");
        revealIO.unobserve(entry.target);
      });
    }, { rootMargin: "0px 0px -8% 0px", threshold: 0.08 });
    reveals.forEach(function (el) { revealIO.observe(el); });
  }

  // ------------------------------------------------------------------
  // 3. MASCOT LIVE2D-LITE CONTROLLER (Blinking + Pointer Eye/Hand Tracking)
  // ------------------------------------------------------------------
  var rig = document.getElementById("mascotRig");
  if (rig && !still) {
    // Natural randomized blinking (paused when hero offscreen or tab hidden)
    var blinkTimer = 0;
    function scheduleBlink() {
      var delay = 2800 + Math.random() * 3400;
      blinkTimer = setTimeout(function () {
        if (heroVisible && document.visibilityState === "visible") {
          rig.classList.add("blinking");
          setTimeout(function () {
            rig.classList.remove("blinking");
            // occasional natural double-blink (~22% chance)
            if (Math.random() < 0.22) {
              setTimeout(function () {
                if (!heroVisible) return;
                rig.classList.add("blinking");
                setTimeout(function () { rig.classList.remove("blinking"); }, 115);
              }, 130);
            }
          }, 125);
        }
        scheduleBlink();
      }, delay);
    }
    scheduleBlink();
    window.addEventListener("beforeunload", function () { clearTimeout(blinkTimer); });

    // Smooth pointer gaze & subtle hand follow (only runs rAF while moving/settling -> 0 idle CPU!)
    if (finePointer && hero) {
      var tx = 0, ty = 0, cx = 0, cy = 0;
      var rafId = 0;
      function tickGaze() {
        rafId = 0;
        cx += (tx - cx) * 0.14;
        cy += (ty - cy) * 0.14;
        if (Math.abs(tx - cx) < 0.015 && Math.abs(ty - cy) < 0.015) {
          cx = tx; cy = ty;
        }
        // Subtle clamped gaze inside eye whites + gentle hand lift
        rig.style.setProperty("--eye-x", (cx * 3.8).toFixed(2) + "px");
        rig.style.setProperty("--eye-y", (cy * 2.2).toFixed(2) + "px");
        rig.style.setProperty("--hand-x", (cx * 4.2).toFixed(2) + "px");
        rig.style.setProperty("--hand-y", (cy * 3.4).toFixed(2) + "px");
        if (cx !== tx || cy !== ty) {
          rafId = requestAnimationFrame(tickGaze);
        }
      }
      function startGaze() {
        if (!rafId) rafId = requestAnimationFrame(tickGaze);
      }
      hero.addEventListener("pointermove", function (e) {
        if (!heroVisible) return;
        var rect = rig.getBoundingClientRect();
        var eyeCenterX = rect.left + rect.width * 0.44;
        var eyeCenterY = rect.top + rect.height * 0.20;
        tx = clamp((e.clientX - eyeCenterX) / (window.innerWidth * 0.45), -1, 1);
        ty = clamp((e.clientY - eyeCenterY) / (window.innerHeight * 0.45), -1, 1);
        startGaze();
      }, { passive: true });
      hero.addEventListener("pointerleave", function () {
        tx = 0; ty = 0;
        startGaze();
      }, { passive: true });
    }
  }

  // ------------------------------------------------------------------
  // 4. SCROLL-PINNED HORIZONTAL DEVICES SHOWCASE + SUBTLE PARALLAX
  // ------------------------------------------------------------------
  var rail = document.getElementById("devicesRail");
  var track = rail ? rail.querySelector(".devices-track") : null;
  var deviceItems = track ? Array.prototype.slice.call(track.querySelectorAll(".device-item")) : [];
  var deviceDots = rail ? Array.prototype.slice.call(rail.querySelectorAll(".devices-dot")) : [];
  var ringWrap = hero ? hero.querySelector(".ring-wrap") : null;
  var watermarks = Array.prototype.slice.call(document.querySelectorAll(".watermark"));

  var travel = 0;
  var railHeight = 0;
  var targetX = 0;
  var currentX = 0;
  var lastDrawnX = -1;
  var activeDevice = 0;
  var trackRaf = 0;

  function measureRail() {
    if (!rail || !track) return;
    if (!wide.matches || still) {
      rail.style.height = "";
      track.style.transform = "";
      travel = 0;
      railHeight = 0;
      targetX = 0;
      currentX = 0;
      lastDrawnX = -1;
      return;
    }
    travel = Math.max(0, track.scrollWidth - window.innerWidth);
    // Comfortable scroll distance proportional to horizontal travel
    railHeight = Math.round(window.innerHeight + travel * 1.05);
    rail.style.height = railHeight + "px";
  }

  function setActiveDot(idx) {
    if (idx === activeDevice) return;
    activeDevice = idx;
    deviceDots.forEach(function (btn, j) { btn.classList.toggle("on", j === idx); });
  }

  // Smooth inertia glide for the horizontal Devices track (stops rAF completely when settled -> 0 idle CPU)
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
    if (currentX !== targetX) {
      trackRaf = requestAnimationFrame(glideTrack);
    }
  }

  // On mobile/tablet touch swipe, keep the Desktop / Phone / TV indicator pills synced passively!
  if (track) {
    var swipeQueued = false;
    track.addEventListener("scroll", function () {
      if (wide.matches || swipeQueued) return;
      swipeQueued = true;
      requestAnimationFrame(function () {
        swipeQueued = false;
        var maxS = Math.max(1, track.scrollWidth - track.clientWidth);
        var p = clamp(track.scrollLeft / maxS, 0, 1);
        setActiveDot(p < 0.34 ? 0 : p < 0.72 ? 1 : 2);
      });
    }, { passive: true });
  }

  // Clickable Desktop / Phone / TV pills scroll cleanly to that device position on both desktop & mobile!
  deviceDots.forEach(function (btn, idx) {
    btn.addEventListener("click", function () {
      if (!rail || !track) return;
      if (!wide.matches || still) {
        if (deviceItems[idx]) {
          track.scrollTo({ left: Math.max(0, deviceItems[idx].offsetLeft - 24), behavior: still ? "auto" : "smooth" });
          setActiveDot(idx);
        }
        return;
      }
      var railTop = rail.getBoundingClientRect().top + window.scrollY;
      var frac = deviceDots.length > 1 ? idx / (deviceDots.length - 1) : 0;
      var targetY = railTop + frac * Math.max(0, railHeight - window.innerHeight);
      window.scrollTo({ top: targetY, behavior: "smooth" });
    });
  });

  var scrollQueued = false;
  function renderScroll() {
    scrollQueued = false;
    var vh = window.innerHeight;

    // Horizontal Devices track (smooth damped glide on desktop)
    if (travel > 0 && rail && track) {
      var rect = rail.getBoundingClientRect();
      var span = Math.max(1, railHeight - vh);
      var progress = clamp(-rect.top / span, 0, 1);
      targetX = progress * travel;
      if (!trackRaf) trackRaf = requestAnimationFrame(glideTrack);
      var idx = progress < 0.36 ? 0 : progress < 0.72 ? 1 : 2;
      setActiveDot(idx);
    }

    // Gentle Hero ring scroll parallax
    if (ringWrap && heroVisible) {
      var hy = clamp(window.scrollY / Math.max(1, vh), 0, 1.2);
      ringWrap.style.transform = "translate3d(0, " + (-52 + hy * 10).toFixed(2) + "%, 0) rotate(" + (hy * 28).toFixed(2) + "deg)";
    }

    // Subtle horizontal drift on visible watermarks (desktop only — mobile saves GPU frames!)
    if (wide.matches) {
      for (var i = 0; i < watermarks.length; i++) {
        var wm = watermarks[i];
        var r = wm.parentElement.getBoundingClientRect();
        if (r.bottom < -100 || r.top > vh + 100) continue;
        var p = clamp((vh - r.top) / (vh + r.height), 0, 1) - 0.5;
        wm.style.transform = "translate3d(calc(-50% + " + (p * -70).toFixed(1) + "px), -50%, 0)";
      }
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
  // 5. FAQ ACCORDION (smooth grid-rows expansion)
  // ------------------------------------------------------------------
  var faqItems = Array.prototype.slice.call(document.querySelectorAll(".faq-item"));
  faqItems.forEach(function (item) {
    var btn = item.querySelector(".faq-q");
    if (!btn) return;
    btn.addEventListener("click", function () {
      var willOpen = !item.classList.contains("open");
      faqItems.forEach(function (other) {
        if (other !== item && other.classList.contains("open")) {
          other.classList.remove("open");
          var ob = other.querySelector(".faq-q");
          if (ob) ob.setAttribute("aria-expanded", "false");
        }
      });
      item.classList.toggle("open", willOpen);
      btn.setAttribute("aria-expanded", String(willOpen));
    });
  });
})();
