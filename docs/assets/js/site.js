// shared interactive feel across homepage, download pages, changelog, and wiki:
// pressBounce buttons, interactive app bottom bar tour, and smoothly shrinking top bar
(function () {
  var still = window.matchMedia && window.matchMedia("(prefers-reduced-motion: reduce)").matches;

  // pressBounce: down squishes, up springs back past and settles
  document.addEventListener("pointerdown", function (e) {
    var el = e.target.closest(".press");
    if (!el) return;
    el.classList.add("down");
    var up = function () {
      el.classList.remove("down");
      window.removeEventListener("pointerup", up);
      window.removeEventListener("pointercancel", up);
    };
    window.addEventListener("pointerup", up);
    window.addEventListener("pointercancel", up);
  });

  // interactive app bottom bar tour (works on homepage and wiki)
  document.querySelectorAll(".tour").forEach(function (tour) {
    var tabs = tour.querySelectorAll(".navbar button");
    var shots = tour.querySelectorAll(".phone img");
    var hl = tour.querySelector(".hl");
    var caption = tour.querySelector(".tour-caption");
    var capTitle = tour.querySelector(".tour-bar-title");
    var capSub = tour.querySelector(".tour-bar-sub");

    function placeHighlight(index) {
      if (!hl || !tabs[index]) return;
      var btn = tabs[index];
      hl.style.left = (btn.offsetLeft + 4) + "px";
      hl.style.width = (btn.offsetWidth - 8) + "px";
    }

    tabs.forEach(function (tab, i) {
      tab.addEventListener("click", function () {
        tabs.forEach(function (t, j) {
          t.classList.toggle("on", i === j);
          t.setAttribute("aria-selected", i === j ? "true" : "false");
        });
        shots.forEach(function (s, j) {
          if (j === i && s.dataset.src) {
            s.src = s.dataset.src;
            delete s.dataset.src;
          }
          s.classList.toggle("on", i === j);
        });
        placeHighlight(i);
        if (capTitle && tab.dataset.title) {
          capTitle.textContent = tab.dataset.title;
        }
        if (capSub && tab.dataset.sub) {
          capSub.textContent = tab.dataset.sub;
        }
        if (caption) {
          caption.textContent = tab.dataset.caption || "";
        }
      });
    });

    // initial highlight sizing + re-sync once section enters viewport (safe with content-visibility: auto)
    function syncActive() {
      var active = 0;
      tabs.forEach(function (t, idx) { if (t.classList.contains("on")) active = idx; });
      placeHighlight(active);
    }
    requestAnimationFrame(syncActive);
    if ("IntersectionObserver" in window) {
      var tourIO = new IntersectionObserver(function (entries) {
        if (entries[0] && entries[0].isIntersecting) requestAnimationFrame(syncActive);
      }, { threshold: 0.05 });
      tourIO.observe(tour);
    }
    window.addEventListener("resize", syncActive, { passive: true });
  });

  // shared top navigation: smooth scroll-driven shrink + mobile menu toggle
  var topnav = document.getElementById("topnav");
  if (topnav) {
    var nav = topnav.querySelector(".nav");
    var toggle = topnav.querySelector(".nav-toggle");
    if (nav && toggle) {
      toggle.addEventListener("click", function () {
        var open = nav.classList.toggle("open");
        toggle.setAttribute("aria-expanded", String(open));
      });
      nav.querySelectorAll(".nav-links a").forEach(function (a) {
        a.addEventListener("click", function () {
          nav.classList.remove("open");
          toggle.setAttribute("aria-expanded", "false");
        });
      });
      document.addEventListener("click", function (e) {
        if (nav.classList.contains("open") && !nav.contains(e.target)) {
          nav.classList.remove("open");
          toggle.setAttribute("aria-expanded", "false");
        }
      });
    }

    var lastP = -1;
    var navQueued = false;
    function syncNav() {
      navQueued = false;
      var y = window.scrollY || window.pageYOffset || 0;
      // smoothly shrink from 0 to 1 over the first 280px of scroll
      var p = still ? (y > 24 ? 1 : 0) : Math.max(0, Math.min(1, y / 280));
      p = Math.round(p * 1000) / 1000;
      if (p !== lastP) {
        lastP = p;
        topnav.style.setProperty("--nav-p", String(p));
        topnav.classList.toggle("solid", p > 0.04);
        topnav.classList.toggle("compact", p > 0.65);
      }
    }
    function queueNav() {
      if (navQueued) return;
      navQueued = true;
      requestAnimationFrame(syncNav);
    }
    syncNav();
    window.addEventListener("scroll", queueNav, { passive: true });
    window.addEventListener("resize", queueNav, { passive: true });
  }
})();
