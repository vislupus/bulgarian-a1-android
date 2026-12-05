/*
 * Lesson page behaviour: fills in saved answers, saves new ones through the native
 * LessonBridge (debounced), checks answers against the lesson's answer key, remembers
 * the reading position and keeps the focused field visible above the keyboard.
 * No network access, no storage in the page itself.
 */
(function () {
  'use strict';
  var S = window.__lesson || { token: '', scroll: 0, debounce: 400, scrollInterval: 500, maxLength: 300, answers: {} };
  var bridge = window.LessonBridge || null;
  var pending = {};
  var timers = {};

  function send(key, value) {
    if (!bridge) { return; }
    try { bridge.save(S.token, key, value); } catch (e) { /* page is closing; nothing to do */ }
  }

  function flushKey(key) {
    if (timers[key]) { clearTimeout(timers[key]); delete timers[key]; }
    if (Object.prototype.hasOwnProperty.call(pending, key)) {
      var value = pending[key];
      delete pending[key];
      send(key, value);
    }
  }

  function queue(key, value) {
    pending[key] = value;
    if (timers[key]) { clearTimeout(timers[key]); }
    timers[key] = setTimeout(function () { flushKey(key); }, S.debounce);
  }

  function fit(input) {
    if (input.classList.contains('cell')) { return; }
    var base = parseFloat(input.getAttribute('data-w')) || 3;
    input.style.width = Math.max(base, input.value.length + 1.5) + 'ch';
  }

  var blanks = Array.prototype.slice.call(document.querySelectorAll('input.blank'));
  blanks.forEach(function (input, index) {
    var key = input.getAttribute('data-k');
    input.maxLength = S.maxLength;
    if (Object.prototype.hasOwnProperty.call(S.answers, key)) { input.value = S.answers[key]; }
    fit(input);
    input.addEventListener('input', function () { fit(input); queue(key, input.value); });
    input.addEventListener('blur', function () { flushKey(key); });
    input.addEventListener('keydown', function (e) {
      if (e.key === 'Enter') {
        e.preventDefault();
        flushKey(key);
        var next = blanks[index + 1];
        if (next) { next.focus(); } else { input.blur(); }
      }
    });
  });

  Array.prototype.forEach.call(document.querySelectorAll('input.chk'), function (box) {
    var key = box.getAttribute('data-k');
    box.checked = S.answers[key] === '1';
    box.addEventListener('change', function () { send(key, box.checked ? '1' : ''); });
  });

  // ---- answer check (S.key: field -> {a: accepted, c: case-sensitive, o: any word order, e: empty is correct, f: free, x: example}) ----
  var KEY = S.key || {};
  var MSG = S.msg || {};
  var LATIN = /[a-z]/i;
  var CYRILLIC = /[Ѐ-ӿ]/;

  // Stress marks, quotes, punctuation, extra spaces and (usually) letter case do not count.
  function norm(text, caseSensitive) {
    var s = String(text).normalize('NFD').replace(/[̀́]/g, '').normalize('NFC');
    s = s.replace(/[‘’‚‛“”„«»"'`]/g, '');
    s = s.replace(/[.,!?;:·…‒–—\-()\[\]\/]/g, ' ');
    s = s.replace(/\s+/g, ' ').trim();
    return caseSensitive ? s : s.toLowerCase();
  }

  function comparable(text, k) {
    var s = norm(text, k.c);
    return k.o ? s.split(' ').sort().join(' ') : s;
  }

  function isRight(value, k) {
    var v = comparable(value, k);
    for (var i = 0; i < k.a.length; i++) { if (comparable(k.a[i], k) === v) { return true; } }
    return false;
  }

  // Exposed for the automated page checks (they compare every key answer with the checker itself).
  window.__answerCheck = { norm: norm, isRight: isRight };

  function fmt(text) {
    var args = arguments;
    return String(text || '').replace(/%(\d)\$d/g, function (m, n) { return String(args[+n]); });
  }

  function keyOf(input) { return KEY[input.getAttribute('data-k')]; }

  function checkedFields(section) {
    return Array.prototype.filter.call(section.querySelectorAll('input.blank'), function (i) { return !!keyOf(i); });
  }

  function remove(el) { if (el && el.parentNode) { el.parentNode.removeChild(el); } }

  function clearMark(input) {
    input.classList.remove('ok', 'bad', 'miss');
    input.removeAttribute('aria-invalid');
    var next = input.nextElementSibling;
    if (next && next.classList.contains('mk')) { remove(next); }
  }

  function mark(input, state) {
    clearMark(input);
    input.classList.add(state);
    if (state === 'miss') { return; }
    if (state === 'bad') { input.setAttribute('aria-invalid', 'true'); }
    var m = document.createElement('span');
    m.className = 'mk ' + state;
    m.textContent = state === 'ok' ? '✓' : '✗';
    m.setAttribute('role', 'img');
    m.setAttribute('aria-label', state === 'ok' ? (MSG.markOk || 'correct') : (MSG.markBad || 'wrong'));
    input.parentNode.insertBefore(m, input.nextSibling);
  }

  function check(section, bar) {
    var total = 0, right = 0, empty = 0, free = 0, latin = false;
    checkedFields(section).forEach(function (input) {
      var k = keyOf(input);
      if (k.f) { free++; return; }
      total++;
      var value = input.value.trim();
      if (!value && k.e) { right++; mark(input, 'ok'); return; }
      if (!value) { empty++; mark(input, 'miss'); return; }
      if (isRight(value, k)) { right++; mark(input, 'ok'); return; }
      mark(input, 'bad');
      if (LATIN.test(value) && CYRILLIC.test(k.a[0])) { latin = true; }
    });
    var lines = [right === total ? fmt(MSG.allCorrect, total) : fmt(MSG.correct, right, total)];
    if (empty > 0) { lines.push(fmt(MSG.empty, empty)); }
    if (latin) { lines.push(MSG.latin); }
    if (free > 0) { lines.push(MSG.free); }
    var res = bar.querySelector('.ck-res');
    res.textContent = lines.join('\n');
    res.classList.toggle('good', right === total);
    res.hidden = false;
  }

  function reveal(section, show) {
    Array.prototype.forEach.call(section.querySelectorAll('.ans'), remove);
    Array.prototype.forEach.call(section.querySelectorAll('.sol'), function (d) { d.hidden = !show; });
    if (!show) { return; }
    checkedFields(section).forEach(function (input) {
      var k = keyOf(input);
      var text;
      if (k.f) {
        if (!k.x) { return; }
        text = (MSG.example ? MSG.example + ' ' : '') + k.x;
      } else {
        if (input.value.trim() && isRight(input.value, k)) { return; }
        text = k.a[0];
      }
      var s = document.createElement('span');
      s.className = k.f ? 'ans ex' : 'ans';
      s.textContent = text;
      var after = input.nextElementSibling && input.nextElementSibling.classList.contains('mk') ? input.nextElementSibling : input;
      after.parentNode.insertBefore(s, after.nextSibling);
    });
  }

  Array.prototype.forEach.call(document.querySelectorAll('.ck'), function (bar) {
    var section = bar.closest('section');
    var checkButton = bar.querySelector('.ck-check');
    var showButton = bar.querySelector('.ck-show');
    if (checkButton) {
      checkButton.addEventListener('click', function () {
        var a = document.activeElement;
        if (a && a.tagName === 'INPUT') { a.blur(); }
        check(section, bar);
      });
    }
    if (showButton) {
      showButton.addEventListener('click', function () {
        var on = showButton.getAttribute('aria-pressed') !== 'true';
        showButton.setAttribute('aria-pressed', on ? 'true' : 'false');
        var label = showButton.querySelector('span');
        if (label) { label.textContent = on ? (MSG.hide || 'Hide answers') : (MSG.show || 'Show answers'); }
        reveal(section, on);
      });
    }
  });
  // A changed answer is no longer "checked".
  blanks.forEach(function (input) {
    if (keyOf(input)) { input.addEventListener('input', function () { clearMark(input); }); }
  });

  // ---- reading position ----
  var lastRatio = -1;
  var scrollTimer = null;
  function ratio() {
    var max = document.documentElement.scrollHeight - window.innerHeight;
    if (max <= 0) { return 0; }
    return Math.min(1, Math.max(0, window.scrollY / max));
  }
  function reportScroll(force) {
    var r = ratio();
    if (!force && Math.abs(r - lastRatio) < 0.002) { return; }
    lastRatio = r;
    if (bridge) { try { bridge.scroll(S.token, r); } catch (e) { /* ignore */ } }
  }
  window.addEventListener('scroll', function () {
    if (scrollTimer) { return; }
    scrollTimer = setTimeout(function () { scrollTimer = null; reportScroll(false); }, S.scrollInterval);
  }, { passive: true });

  function restore() {
    if (S.scroll > 0) {
      var max = document.documentElement.scrollHeight - window.innerHeight;
      if (max > 0) { window.scrollTo(0, Math.round(S.scroll * max)); }
    }
    lastRatio = ratio();
  }
  if (document.readyState === 'complete') { restore(); }
  else { window.addEventListener('load', function () { requestAnimationFrame(restore); }); }

  // Keep the focused field visible when the keyboard opens (the page is resized).
  window.addEventListener('resize', function () {
    var a = document.activeElement;
    if (a && a.tagName === 'INPUT' && a.type === 'text') {
      setTimeout(function () { a.scrollIntoView({ block: 'center' }); }, 60);
    }
  });

  // Called by the app before the page is paused, replaced or closed.
  window.__flush = function () {
    Object.keys(pending).forEach(flushKey);
    reportScroll(true);
    return true;
  };
  document.addEventListener('visibilitychange', function () {
    if (document.visibilityState === 'hidden') { window.__flush(); }
  });
})();
