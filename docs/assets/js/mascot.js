// the mascot, alive: one picture bent on the gpu so she breathes, blinks, sways and shows mochy on her phone
(function () {
  var still = window.matchMedia && window.matchMedia("(prefers-reduced-motion: reduce)").matches;
  var finePointer = window.matchMedia && window.matchMedia("(hover: hover) and (pointer: fine)").matches;
  var IMG = "assets/img/";
  var VERSION = "?v=20261204b";

  // numbers from tools/web/mascot_rig.py, all 0..1 across the picture
  var RIG = {
    size: [1100, 1896],
    eyeBox: [0.28542, 0.15676, 0.3211, 0.06359],
    screenH: [4.347029, -0.163575, -0.054529, 0.674863, 3.621716, -0.008389, -3.359845, -0.728987, 1.0],
    grid: [4, 2, 7],
    elbow: [0.82059, 0.60633],
    wrist: [0.93272, 0.50873],
    neck: [0.41794, 0.36676]
  };
  // room around the picture for hair tips and the phone to move into, as parts of its width and height
  var PAD = { left: 0.03, right: 0.05, top: 0.02, bottom: 0 };

  var VERT = "#version 300 es\n" +
    "out vec2 vUv;\n" +
    "void main() {\n" +
    "  vec2 p = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);\n" +
    "  vUv = vec2(p.x, 1.0 - p.y);\n" +
    "  gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);\n" +
    "}\n";

  var FRAG = [
    "#version 300 es",
    "precision highp float;",
    "in vec2 vUv;",
    "out vec4 outColor;",
    "uniform sampler2D uArt, uRig, uEyes, uScreens;",
    "uniform vec2 uSize, uScale, uShift, uElbow, uWrist, uNeck, uStr, uGaze, uGrid;",
    "uniform vec4 uEyeBox;",
    "uniform mat3 uScreenH;",
    "uniform vec3 uScreen;",
    "uniform float uT, uBreath, uHead, uHair, uFore, uHand, uSway, uBlink;",
    // where a point came from if everything around the pivot turned by a
    "vec2 turn(vec2 p, vec2 pivot, float a) {",
    "  vec2 r = p - pivot; float c = cos(a), s = sin(a);",
    "  return pivot + vec2(c * r.x + s * r.y, -s * r.x + c * r.y) - p;",
    "}",
    "vec3 screenAt(vec2 s, float i) {",
    "  vec2 cell = vec2(mod(i, uGrid.x), floor(i / uGrid.x));",
    "  return texture(uScreens, (cell + clamp(s, 0.004, 0.996)) / uGrid).rgb;",
    "}",
    "void main() {",
    "  vec2 uv = vUv * uScale - uShift;",
    "  vec2 p = uv * uSize;",
    "  vec3 w = texture(uRig, clamp(uv, 0.0, 1.0)).rgb;",
    "  float y = uv.y;",
    "  float hairW = y < 0.37 ? w.r : 0.0;",
    "  float strW = y < 0.37 ? 0.0 : w.r;",
    "  float gazeW = y < 0.26 ? w.g : 0.0;",
    "  float clothW = y < 0.26 ? 0.0 : w.g;",
    "  float fore = min(w.b / 0.6, 1.0);",
    "  float hand = clamp((w.b - 0.6) / 0.4, 0.0, 1.0);",
    "  float side = sign(uv.x - 0.42);",
    "  vec2 off = vec2(0.0);",
    // breathing: everything above the hips rises and the chest widens, the legs stay planted
    "  float rise = smoothstep(0.858, 0.444, y);",
    "  off.y += uBreath * 9.0 * rise;",
    "  float chest = exp(-pow((y - 0.5) / 0.13, 2.0));",
    "  off.x -= clamp((p.x - 460.0) / 260.0, -1.0, 1.0) * 3.5 * uBreath * chest;",
    "  off.x += rise * uSway;",
    // the head tilts on the neck, the hair follows a beat late and the wind combs through it
    "  float headW = smoothstep(0.393, 0.340, y) * (1.0 - min(w.b * 1.6, 1.0));",
    "  off += headW * turn(p, uNeck * uSize, uHead);",
    "  off += hairW * turn(p, uNeck * uSize, uHair - uHead);",
    "  float wind = sin(uT * 0.9 + uv.x * 6.0) * 0.6 + sin(uT * 1.73 + uv.x * 9.0 + 1.3) * 0.28 + sin(uT * 0.37) * 0.3;",
    "  off.x += hairW * 6.5 * wind;",
    "  off.y += hairW * 1.6 * sin(uT * 1.1 + uv.x * 7.0);",
    // drawstrings swing from where they leave the hood, each on its own beat
    "  off.x += strW * 390.0 * (uv.x < 0.4 ? uStr.x : uStr.y);",
    // the hoodie's loose cloth drifts and opens a touch on every breath in
    "  float cloth = sin(uT * 0.83 + y * 5.0 + side * 1.7) * 5.0 + sin(uT * 1.9 + y * 8.0) * 1.6;",
    "  off.x += clothW * (cloth - side * 3.0 * uBreath);",
    "  off.y += clothW * 1.5 * sin(uT * 1.2 + uv.x * 4.0);",
    // the arm holding the phone bobs from the elbow and the hand tilts after it
    "  off += fore * turn(p, uElbow * uSize, uFore);",
    "  off += hand * turn(p, uWrist * uSize, uHand);",
    "  off -= gazeW * uGaze * vec2(7.0, 3.5);",
    "  vec2 suv = (p + off) / uSize;",
    "  vec4 c = vec4(0.0);",
    "  if (suv.x >= 0.0 && suv.y >= 0.0 && suv.x <= 1.0 && suv.y <= 1.0) c = texture(uArt, suv);",
    // a blink swaps in the painted lids, already lined up with the face
    "  if (uBlink > 0.5) {",
    "    vec2 e = (suv - uEyeBox.xy) / uEyeBox.zw;",
    "    if (e.x >= 0.0 && e.y >= 0.0 && e.x <= 1.0 && e.y <= 1.0) {",
    "      vec4 k = texture(uEyes, vec2(e.x, (clamp(e.y, 0.004, 0.996) + (uBlink > 1.5 ? 1.0 : 0.0)) * 0.5));",
    "      c = k + c * (1.0 - k.a);",
    "    }",
    "  }",
    // the phone's screen sits behind the see-through hole in the art, so the fingers stay in front of it
    "  if (c.a < 0.999) {",
    "    vec3 h = uScreenH * vec3(suv, 1.0);",
    "    vec2 s = h.xy / h.z;",
    "    if (s.x > -0.02 && s.y > -0.02 && s.x < 1.02 && s.y < 1.02) {",
    "      vec3 sc = mix(screenAt(s, uScreen.x), screenAt(s, uScreen.y), uScreen.z);",
    "      c = c + vec4(sc, 1.0) * (1.0 - c.a);",
    "    }",
    "  }",
    "  outColor = c;",
    "}"
  ].join("\n");

  function loadImage(src) {
    return new Promise(function (resolve, reject) {
      var im = new Image();
      im.decoding = "async";
      im.onload = function () { resolve(im); };
      im.onerror = reject;
      im.src = src;
    });
  }

  function compile(gl, type, src) {
    var sh = gl.createShader(type);
    gl.shaderSource(sh, src);
    gl.compileShader(sh);
    if (!gl.getShaderParameter(sh, gl.COMPILE_STATUS)) throw new Error(gl.getShaderInfoLog(sh));
    return sh;
  }

  function texture(gl, unit, image, opts) {
    var tex = gl.createTexture();
    gl.activeTexture(gl.TEXTURE0 + unit);
    gl.bindTexture(gl.TEXTURE_2D, tex);
    gl.pixelStorei(gl.UNPACK_PREMULTIPLY_ALPHA_WEBGL, !!opts.premultiply);
    // the weight map is data, not a photo, so the browser mustn't colour-correct it
    gl.pixelStorei(gl.UNPACK_COLORSPACE_CONVERSION_WEBGL, opts.raw ? gl.NONE : gl.BROWSER_DEFAULT_WEBGL);
    gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, image);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
    if (opts.mips) {
      gl.generateMipmap(gl.TEXTURE_2D);
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR_MIPMAP_LINEAR);
    } else {
      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR);
    }
    return tex;
  }

  function ease(x) { return 0.5 - 0.5 * Math.cos(Math.PI * x); }

  // breaths aren't a metronome: each one gets its own length and depth, in, out, then a short rest
  function Breath() {
    this.start = 0;
    this.len = 4.6;
    this.depth = 1;
  }
  Breath.prototype.at = function (t) {
    var f = (t - this.start) / this.len;
    if (f >= 1 || f < 0) {
      this.start = t;
      this.len = 4.1 + Math.random() * 1.4;
      this.depth = 0.82 + Math.random() * 0.3;
      f = 0;
    }
    if (f < 0.38) return ease(f / 0.38) * this.depth;
    if (f < 0.9) return (1 - ease((f - 0.38) / 0.52)) * this.depth;
    return 0;
  };

  function Mascot(rig) {
    this.rig = rig;
    this.canvas = rig.querySelector("canvas");
    this.running = false;
    this.visible = false;
    this.ready = false;
    this.breath = new Breath();
    this.hair = 0;
    this.gaze = [0, 0];
    this.gazeTarget = [0, 0];
    this.lastPointer = -1e9;
    this.nextSaccade = 0;
    this.blinkAt = 1.6 + Math.random() * 2;
    this.blinkFrames = [];
    this.screen = { from: 0, to: 0, since: -10, next: 2.2 };
    this.last = 0;
  }

  Mascot.prototype.init = function () {
    var self = this;
    var gl = this.canvas.getContext("webgl2", { premultipliedAlpha: true, alpha: true, antialias: false });
    if (!gl) return Promise.reject(new Error("no webgl2"));
    this.gl = gl;
    var prog = gl.createProgram();
    gl.attachShader(prog, compile(gl, gl.VERTEX_SHADER, VERT));
    gl.attachShader(prog, compile(gl, gl.FRAGMENT_SHADER, FRAG));
    gl.linkProgram(prog);
    if (!gl.getProgramParameter(prog, gl.LINK_STATUS)) return Promise.reject(new Error(gl.getProgramInfoLog(prog)));
    this.prog = prog;
    var names = ["uArt", "uRig", "uEyes", "uScreens", "uSize", "uScale", "uShift", "uElbow", "uWrist", "uNeck", "uStr",
      "uGaze", "uGrid", "uEyeBox", "uScreenH", "uScreen", "uT", "uBreath", "uHead", "uHair", "uFore", "uHand", "uSway", "uBlink"];
    this.u = {};
    names.forEach(function (n) { self.u[n] = gl.getUniformLocation(prog, n); });
    this.canvas.addEventListener("webglcontextlost", function (e) {
      e.preventDefault();
      self.stop();
      self.rig.classList.remove("live");
    });
    return Promise.all([
      loadImage(IMG + "mascot.webp" + VERSION),
      loadImage(IMG + "mascot-rig.png" + VERSION),
      loadImage(IMG + "mascot-eyes.webp" + VERSION),
      loadImage(IMG + "mascot-screens.webp" + VERSION)
    ]).then(function (ims) {
      gl.useProgram(prog);
      texture(gl, 0, ims[0], { premultiply: true, mips: true });
      texture(gl, 1, ims[1], { raw: true });
      texture(gl, 2, ims[2], { premultiply: true, mips: true });
      texture(gl, 3, ims[3], { mips: true });
      var u = self.u;
      gl.uniform1i(u.uArt, 0);
      gl.uniform1i(u.uRig, 1);
      gl.uniform1i(u.uEyes, 2);
      gl.uniform1i(u.uScreens, 3);
      gl.uniform2f(u.uSize, RIG.size[0], RIG.size[1]);
      gl.uniform2f(u.uScale, 1 + PAD.left + PAD.right, 1 + PAD.top + PAD.bottom);
      gl.uniform2f(u.uShift, PAD.left, PAD.top);
      gl.uniform2fv(u.uElbow, RIG.elbow);
      gl.uniform2fv(u.uWrist, RIG.wrist);
      gl.uniform2fv(u.uNeck, RIG.neck);
      gl.uniform2f(u.uGrid, RIG.grid[0], RIG.grid[1]);
      gl.uniform4fv(u.uEyeBox, RIG.eyeBox);
      gl.uniformMatrix3fv(u.uScreenH, false, RIG.screenH);
      gl.clearColor(0, 0, 0, 0);
      self.ready = true;
      self.resize();
      if ("ResizeObserver" in window) new ResizeObserver(function () { self.resize(); self.draw(self.last); }).observe(self.rig);
      else window.addEventListener("resize", function () { self.resize(); }, { passive: true });
    });
  };

  Mascot.prototype.resize = function () {
    var box = this.rig.getBoundingClientRect();
    var dpr = Math.min(window.devicePixelRatio || 1, 2);
    var w = Math.max(1, Math.round(box.width * (1 + PAD.left + PAD.right) * dpr));
    var h = Math.max(1, Math.round(box.height * (1 + PAD.top + PAD.bottom) * dpr));
    if (this.canvas.width !== w || this.canvas.height !== h) {
      this.canvas.width = w;
      this.canvas.height = h;
    }
  };

  Mascot.prototype.lookAt = function (x, y) {
    this.gazeTarget[0] = Math.max(-1, Math.min(1, x));
    this.gazeTarget[1] = Math.max(-1, Math.min(1, y));
    this.lastPointer = this.last;
  };

  // a real blink: lids half down, shut, half up, open; now and then a quick second one
  Mascot.prototype.blinkState = function (t) {
    if (!this.blinkFrames.length && t >= this.blinkAt) {
      var twice = Math.random() < 0.18;
      this.blinkFrames = [[t, 1], [t + 0.045, 2], [t + 0.12, 1], [t + 0.17, 0]];
      if (twice) this.blinkFrames.push([t + 0.3, 1], [t + 0.34, 2], [t + 0.4, 1], [t + 0.45, 0]);
      this.blinkAt = t + (twice ? 0.45 : 0.17) + 2.4 + Math.random() * 3.8;
    }
    var state = 0;
    for (var i = 0; i < this.blinkFrames.length && this.blinkFrames[i][0] <= t; i++) state = this.blinkFrames[i][1];
    if (this.blinkFrames.length && t >= this.blinkFrames[this.blinkFrames.length - 1][0]) this.blinkFrames = [];
    return state;
  };

  Mascot.prototype.draw = function (t) {
    if (!this.ready) return;
    var gl = this.gl;
    var u = this.u;
    var dt = Math.min(0.1, Math.max(0, t - this.last));
    this.last = t;
    var b = still ? 0.3 : this.breath.at(t);
    var head = 0.009 * Math.sin(t * 0.85) + 0.004 * Math.sin(t * 0.37 + 1) - 0.006 * b;
    this.hair += (head - this.hair) * (1 - Math.exp(-dt / 0.28));
    var fore = 0.012 * Math.sin(t * 1.35 + 0.6) + 0.004 * Math.sin(t * 0.6) - 0.004 * b;
    var hand = 0.016 * Math.sin(t * 1.35 - 0.3) + 0.004 * Math.sin(t * 2.3);
    var strL = 0.017 * Math.sin(t * 2.05) + 0.008 * Math.sin(t * 0.9 + 1.1);
    var strR = 0.017 * Math.sin(t * 2.05 + 0.8) + 0.008 * Math.sin(t * 0.9 + 2.0);
    var sway = 2.2 * Math.sin(t * 0.42) + 0.8 * Math.sin(t * 0.19 + 2);

    // with no pointer around she glances about on her own every few seconds
    if (t - this.lastPointer > 2.5 && t >= this.nextSaccade) {
      this.gazeTarget = [(Math.random() - 0.5) * 0.9, (Math.random() - 0.5) * 0.5];
      if (Math.random() < 0.4) this.gazeTarget = [0, 0];
      this.nextSaccade = t + 1.8 + Math.random() * 3;
    }
    var k = 1 - Math.exp(-dt / 0.06);
    this.gaze[0] += (this.gazeTarget[0] - this.gaze[0]) * k;
    this.gaze[1] += (this.gazeTarget[1] - this.gaze[1]) * k;

    var blink = still ? 0 : this.blinkState(t);

    // the phone opens on mochy's logo, then flips through real screens
    var sc = this.screen;
    if (!still && t >= sc.next) {
      sc.from = sc.to;
      sc.to = sc.to + 1 >= RIG.grid[2] ? 1 : sc.to + 1;
      sc.since = t;
      sc.next = t + 3.4;
    }
    var mix = still ? 1 : Math.min(1, (t - sc.since) / 0.45);
    var from = still ? 1 : sc.from;
    var to = still ? 1 : sc.to;

    gl.viewport(0, 0, this.canvas.width, this.canvas.height);
    gl.clear(gl.COLOR_BUFFER_BIT);
    gl.uniform1f(u.uT, t);
    gl.uniform1f(u.uBreath, b);
    gl.uniform1f(u.uHead, still ? 0 : head);
    gl.uniform1f(u.uHair, still ? 0 : this.hair);
    gl.uniform1f(u.uFore, still ? 0 : fore);
    gl.uniform1f(u.uHand, still ? 0 : hand);
    gl.uniform1f(u.uSway, still ? 0 : sway);
    gl.uniform2f(u.uStr, still ? 0 : strL, still ? 0 : strR);
    gl.uniform2f(u.uGaze, this.gaze[0], this.gaze[1]);
    gl.uniform1f(u.uBlink, blink);
    gl.uniform3f(u.uScreen, from, to, ease(mix));
    gl.drawArrays(gl.TRIANGLES, 0, 3);
    if (!this.rig.classList.contains("live")) this.rig.classList.add("live");
  };

  Mascot.prototype.start = function () {
    if (this.running || !this.ready || still) return;
    this.running = true;
    var self = this;
    var origin = performance.now() / 1000 - this.last;
    var drawn = 0;
    function tick(now) {
      if (!self.running) return;
      // her motion is slow, so 60 frames a second is plenty even on a 120 hz screen
      if (now - drawn >= 15) {
        drawn = now;
        self.draw(now / 1000 - origin);
      }
      self.raf = requestAnimationFrame(tick);
    }
    this.raf = requestAnimationFrame(tick);
  };

  Mascot.prototype.stop = function () {
    this.running = false;
    if (this.raf) cancelAnimationFrame(this.raf);
  };

  Mascot.prototype.sync = function () {
    if (this.visible && document.visibilityState === "visible") this.start();
    else this.stop();
  };

  function setUp(rig) {
    var m = new Mascot(rig);
    var started = false;
    function begin() {
      if (started) return;
      started = true;
      m.init().then(function () {
        m.draw(0);
        m.sync();
      }).catch(function () {
        // without webgl2 the plain picture stays, which is the same art without the motion
        rig.classList.remove("live");
      });
    }
    if ("IntersectionObserver" in window) {
      new IntersectionObserver(function (entries) {
        entries.forEach(function (entry) {
          m.visible = entry.isIntersecting;
          if (m.visible) begin();
          m.sync();
        });
      }, { rootMargin: "160px 0px" }).observe(rig);
    } else {
      m.visible = true;
      begin();
    }
    document.addEventListener("visibilitychange", function () { m.sync(); });
    return m;
  }

  var rigs = Array.prototype.slice.call(document.querySelectorAll(".mascot-rig"));
  var mascots = rigs.map(setUp);

  // her eyes follow the pointer while it's over the page near her
  if (finePointer && !still) {
    var queued = false;
    var lastEvent = null;
    window.addEventListener("pointermove", function (e) {
      lastEvent = e;
      if (queued) return;
      queued = true;
      requestAnimationFrame(function () {
        queued = false;
        mascots.forEach(function (m, i) {
          if (!m.running) return;
          var r = rigs[i].getBoundingClientRect();
          var ex = r.left + r.width * 0.45;
          var ey = r.top + r.height * 0.19;
          m.lookAt((lastEvent.clientX - ex) / (window.innerWidth * 0.4), (lastEvent.clientY - ey) / (window.innerHeight * 0.45));
        });
      });
    }, { passive: true });
  }
})();
