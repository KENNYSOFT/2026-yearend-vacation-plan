'use strict';

/**
 * PWA 서비스 워커.
 *
 * 화면 파일만 캐시하고 API 응답은 캐시하지 않는다. 계획은 항상 서버의 최신을 받아야 하고,
 * 오프라인에서 고친 내용은 서비스 워커가 아니라 index.html 이 브라우저 저장소에 남겼다가
 * 다시 연결되면 올린다.
 */

const CACHE = 'trip-plan-v1';
const SHELL = ['/', '/manifest.webmanifest', '/icons/icon.svg'];

self.addEventListener('install', (event) => {
  event.waitUntil(caches.open(CACHE).then((cache) => cache.addAll(SHELL)).then(() => self.skipWaiting()));
});

self.addEventListener('activate', (event) => {
  event.waitUntil(
    caches.keys()
      .then((keys) => Promise.all(keys.filter((key) => key !== CACHE).map((key) => caches.delete(key))))
      .then(() => self.clients.claim()),
  );
});

self.addEventListener('fetch', (event) => {
  const { request } = event;
  const url = new URL(request.url);

  // API 와 로그인 흐름은 캐시를 거치지 않는다.
  if (request.method !== 'GET' || url.pathname.startsWith('/api/') || url.pathname.startsWith('/login')
    || url.pathname === '/logout') {
    return;
  }

  // 네트워크 우선, 실패하면 캐시로 떨어진다. 배포 직후에도 최신을 받는다.
  // 로그인 화면으로 넘겨진 응답은 담지 않는다. 담으면 오프라인에서 계획 대신 로그인 화면이 열린다.
  event.respondWith(
    fetch(request)
      .then((response) => {
        if (response.ok && !response.redirected) {
          const copy = response.clone();
          caches.open(CACHE).then((cache) => cache.put(request, copy));
        }
        return response;
      })
      .catch(() => caches.match(request).then((cached) => cached || caches.match('/'))),
  );
});
