/*
 * FridaMusic motion port. Adapted from Arturo254/OpenTune-Web, js/motion.js
 * (GPL-3.0). Source: https://github.com/Arturo254/OpenTune-Web
 * Adaptation: FridaMusic, 2026. The project's GPL-3.0 license is in /LICENSE.
 * Gallery and release logic remain in script.js.
 */
(() => {
  'use strict';

  const html = document.documentElement;
  const reduceMotion = window.matchMedia('(prefers-reduced-motion: reduce)');
  const coarsePointer = window.matchMedia('(pointer: coarse)');

  function initTheme() {
    const button = document.querySelector('.theme-toggle');
    let savedTheme = null;
    try { savedTheme = localStorage.getItem('fridaMusicTheme'); } catch (_) { /* optional */ }
    const light = savedTheme ? savedTheme === 'light' : window.matchMedia('(prefers-color-scheme: light)').matches;
    html.classList.toggle('theme-light', light);
    button?.setAttribute('aria-pressed', String(light));
    button?.addEventListener('click', () => {
      const nextLight = !html.classList.contains('theme-light');
      html.classList.toggle('theme-light', nextLight);
      button.setAttribute('aria-pressed', String(nextLight));
      try { localStorage.setItem('fridaMusicTheme', nextLight ? 'light' : 'dark'); } catch (_) { /* optional */ }
    });
  }

  function splitHeroTitle(title) {
    const chars = [];
    title.querySelectorAll('.port-title-line').forEach((line) => {
      const word = line.textContent;
      line.replaceChildren();
      line.setAttribute('aria-hidden', 'true');
      Array.from(word).forEach((letter) => {
        const mask = document.createElement('span');
        mask.className = 'port-char-mask';
        const char = document.createElement('span');
        char.className = 'port-char';
        char.textContent = letter;
        mask.append(char);
        line.append(mask);
        chars.push(char);
      });
    });
    return chars;
  }

  function boot() {
    initTheme();
    if (reduceMotion.matches || !window.gsap || !window.ScrollTrigger) return;

    const { gsap, ScrollTrigger } = window;
    gsap.registerPlugin(ScrollTrigger);
    gsap.defaults({ ease: 'power3.out', duration: 0.85 });
    html.classList.add('port-gsap-motion');
    window.__fridaMotion = true;

    let lenis = null;
    if (window.Lenis) {
      lenis = new window.Lenis({ lerp: 0.085, smoothWheel: true, wheelMultiplier: 0.95, touchMultiplier: 1.4 });
      lenis.on('scroll', ScrollTrigger.update);
      gsap.ticker.add((time) => lenis.raf(time * 1000));
      gsap.ticker.lagSmoothing(0);
      document.addEventListener('click', (event) => {
        const link = event.target.closest('a[href^="#"]');
        if (!link) return;
        const hash = link.getAttribute('href');
        const target = hash && hash !== '#' ? document.querySelector(hash) : null;
        if (!target) return;
        event.preventDefault();
        lenis.scrollTo(target, { offset: -96, duration: 1.35, easing: (t) => 1 - Math.pow(1 - t, 4) });
        history.replaceState(null, '', hash);
      });
      document.querySelectorAll('dialog').forEach((dialog) => {
        dialog.setAttribute('data-lenis-prevent', '');
        new MutationObserver(() => { if (dialog.open) lenis.stop(); else lenis.start(); })
          .observe(dialog, { attributes: true, attributeFilter: ['open'] });
      });
    }

    const hero = document.querySelector('[data-hero-root]');
    if (hero) {
      const title = hero.querySelector('[data-hero-title]');
      const chars = title ? splitHeroTitle(title) : [];
      const timeline = gsap.timeline({ defaults: { ease: 'power4.out' } });
      timeline.fromTo('[data-hero-shape]', { autoAlpha: 0, scale: 0.55 },
        { autoAlpha: 1, scale: 1, duration: 1.6, ease: 'expo.out', stagger: 0.12 }, 0);
      timeline.fromTo('[data-hero-img]', { autoAlpha: 0, y: 80, scale: 0.94 },
        { autoAlpha: 1, y: 0, scale: 1, duration: 1.5, ease: 'expo.out', stagger: 0.12 }, 0.25);
      if (chars.length) timeline.fromTo(chars, { yPercent: 115, autoAlpha: 0 },
        { yPercent: 0, autoAlpha: 1, duration: 1.15, stagger: 0.045 }, 0.35);
      timeline.fromTo('[data-hero-copy]', { y: 28, autoAlpha: 0, filter: 'blur(8px)' },
        { y: 0, autoAlpha: 1, filter: 'blur(0px)', duration: 0.95, stagger: 0.1 }, 0.75);
      timeline.fromTo('[data-hero-cta]', { y: 24, autoAlpha: 0 },
        { y: 0, autoAlpha: 1, duration: 0.9, stagger: 0.08 }, 1.05);
      timeline.fromTo('[data-hero-float]', { y: 30, autoAlpha: 0, scale: 0.9 },
        { y: 0, autoAlpha: 1, scale: 1, duration: 1, stagger: 0.14 }, 1.25);

      gsap.to('.v3-hero-media', {
        y: -42, ease: 'none',
        scrollTrigger: { trigger: hero, start: 'top top', end: 'bottom top', scrub: 1.1 },
      });
      gsap.to(title, {
        '--port-title-width': 85, yPercent: -6, ease: 'none',
        scrollTrigger: { trigger: hero, start: 'top top', end: 'bottom top', scrub: 1.1 },
      });
    }

    const revealGroups = ['.v3-feature-lines', '.v3-download-layout', '.v3-format-row', '.v3-two-column'];
    revealGroups.forEach((selector) => {
      const group = document.querySelector(selector);
      if (!group) return;
      const items = Array.from(group.children);
      if (!items.length) return;
      gsap.fromTo(items, { y: 40, autoAlpha: 0, scale: 0.97 }, {
        y: 0, autoAlpha: 1, scale: 1, duration: 0.95, ease: 'power4.out', stagger: 0.075,
        scrollTrigger: { trigger: group, start: 'top 82%', once: true },
      });
    });
    document.querySelectorAll('.v3-section-head, .v3-gallery, .v3-integration-visual, .v3-evolution-grid, .v3-support-lines').forEach((element) => {
      gsap.fromTo(element, { y: 28, autoAlpha: 0 }, {
        y: 0, autoAlpha: 1, duration: 0.95, ease: 'power4.out',
        scrollTrigger: { trigger: element, start: 'top 86%', once: true },
      });
    });
    document.querySelectorAll('.v3-gallery-stage').forEach((stage) => {
      const image = stage.querySelector('img');
      const reveal = gsap.timeline({ scrollTrigger: { trigger: stage, start: 'top 84%', once: true } });
      reveal.fromTo(stage, { clipPath: 'inset(0 0 100% 0)' },
        { clipPath: 'inset(0 0 0% 0)', duration: 1.1, ease: 'power4.out' });
      if (image) reveal.fromTo(image, { scale: 1.08 }, { scale: 1, duration: 1.4, ease: 'power3.out' }, 0);
    });

    if (!coarsePointer.matches) {
      document.querySelectorAll('[data-mouse-parallax]').forEach((section) => {
        const setters = Array.from(section.querySelectorAll('[data-mouse-depth]')).map((layer) => ({
          depth: Number(layer.dataset.mouseDepth || 0.04),
          xTo: gsap.quickTo(layer, 'x', { duration: 0.8, ease: 'power3.out' }),
          yTo: gsap.quickTo(layer, 'y', { duration: 0.8, ease: 'power3.out' }),
        }));
        section.addEventListener('pointermove', (event) => {
          const rect = section.getBoundingClientRect();
          const x = event.clientX - rect.left - rect.width / 2;
          const y = event.clientY - rect.top - rect.height / 2;
          setters.forEach((item) => { item.xTo(x * item.depth); item.yTo(y * item.depth); });
        });
        section.addEventListener('pointerleave', () => setters.forEach((item) => { item.xTo(0); item.yTo(0); }));
      });

      document.querySelectorAll('[data-magnetic]').forEach((element) => {
        const strength = Number(element.dataset.magnetic || 0.2);
        const xTo = gsap.quickTo(element, 'x', { duration: 0.45, ease: 'power3.out' });
        const yTo = gsap.quickTo(element, 'y', { duration: 0.45, ease: 'power3.out' });
        element.addEventListener('pointermove', (event) => {
          const rect = element.getBoundingClientRect();
          xTo((event.clientX - rect.left - rect.width / 2) * strength);
          yTo((event.clientY - rect.top - rect.height / 2) * strength);
        });
        element.addEventListener('pointerleave', () => { xTo(0); yTo(0); });
      });

      const cursor = document.querySelector('[data-port-cursor]');
      if (cursor) {
        const label = cursor.querySelector('[data-port-cursor-label]');
        const xTo = gsap.quickTo(cursor, 'x', { duration: 0.35, ease: 'power3.out' });
        const yTo = gsap.quickTo(cursor, 'y', { duration: 0.35, ease: 'power3.out' });
        document.addEventListener('pointermove', (event) => {
          cursor.classList.add('is-on');
          xTo(event.clientX); yTo(event.clientY);
        }, { passive: true });
        document.addEventListener('pointerleave', () => cursor.classList.remove('is-on'));
        document.querySelectorAll('[data-cursor-label]').forEach((element) => {
          element.addEventListener('pointerenter', () => {
            label.textContent = element.dataset.cursorLabel || element.textContent.trim();
            gsap.to(cursor, { width: 72, height: 72, duration: 0.4, ease: 'power3.out' });
          });
          element.addEventListener('pointerleave', () => {
            label.textContent = '';
            gsap.to(cursor, { width: 14, height: 14, duration: 0.4, ease: 'power3.out' });
          });
        });
      }

      document.querySelectorAll('.v3-feature-lines article, .v3-download-layout article, .v3-editorial-block, .v3-evolution-grid > div').forEach((card) => {
        card.classList.add('port-spotlight');
        card.addEventListener('pointermove', (event) => {
          const rect = card.getBoundingClientRect();
          card.style.setProperty('--mx', `${event.clientX - rect.left}px`);
          card.style.setProperty('--my', `${event.clientY - rect.top}px`);
        });
      });
    }

    const marqueeTrack = document.querySelector('[data-marquee] .port-strip-track');
    if (marqueeTrack) {
      const marquee = gsap.to(marqueeTrack, { xPercent: -50, ease: 'none', duration: 38, repeat: -1 });
      let boost = 1;
      if (lenis) lenis.on('scroll', ({ velocity }) => { boost = Math.min(7, 1 + Math.abs(velocity) * 0.35); });
      gsap.ticker.add(() => { boost += (1 - boost) * 0.06; marquee.timeScale(boost); });
      const band = marqueeTrack.closest('[data-marquee]');
      band?.addEventListener('pointerenter', () => marquee.pause());
      band?.addEventListener('pointerleave', () => marquee.play());
    }

    const progress = document.querySelector('.port-scroll-progress span');
    if (progress) gsap.to(progress, { scaleX: 1, ease: 'none', scrollTrigger: { start: 0, end: 'max', scrub: 0.3 } });

    const nav = document.querySelector('.nav-links');
    const pill = nav?.querySelector('.nav-active-pill');
    const links = nav ? Array.from(nav.querySelectorAll('.nav-link[href^="#"]')) : [];
    if (pill && links.length) {
      let active = null;
      const moveTo = (link, instant = false) => {
        if (!link) { gsap.to(pill, { opacity: 0, duration: 0.3 }); return; }
        gsap.to(pill, {
          x: link.offsetLeft, width: link.offsetWidth, opacity: 1,
          duration: instant ? 0 : 0.6, ease: 'expo.out', overwrite: 'auto',
        });
      };
      links.forEach((link) => {
        link.addEventListener('pointerenter', () => moveTo(link));
        const section = document.querySelector(link.getAttribute('href'));
        if (!section) return;
        ScrollTrigger.create({
          trigger: section, start: 'top 55%', end: 'bottom 55%',
          onToggle: (self) => {
            if (self.isActive) {
              active = link;
              links.forEach((item) => item.classList.toggle('is-active', item === link));
              moveTo(link);
            } else if (active === link) {
              active = null; link.classList.remove('is-active'); moveTo(null);
            }
          },
        });
      });
      nav.addEventListener('pointerleave', () => moveTo(active));
      window.addEventListener('resize', () => moveTo(active, true));
    }

    window.addEventListener('load', () => ScrollTrigger.refresh());
    document.fonts?.ready?.then(() => ScrollTrigger.refresh());
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', boot);
  else boot();
  reduceMotion.addEventListener?.('change', (event) => { if (event.matches) location.reload(); });
})();
