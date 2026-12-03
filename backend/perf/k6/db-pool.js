/**
 * P2-5 (B9 확장): DB 커넥션 풀(HikariCP max 10) 포화 테스트
 *
 * - 일반 조회/쓰기 VU 30~50과 무거운 집계 조회(랭킹·소비패턴·영수증)를 동시 실행해
 *   HikariCP 커넥션 획득 타임아웃(5xx)이 발생하지 않는지 검증한다.
 */
import http from 'k6/http';
import { sleep } from 'k6';
import { BASE_URL, authParams, kstCurrentMonth, pickUser, recordResponse } from './lib/common.js';

const DURATION = __ENV.DURATION || '60s';

export const options = {
  scenarios: {
    general_traffic: {
      executor: 'constant-vus',
      vus: 30,
      duration: DURATION,
      exec: 'generalFlow',
    },
    heavy_queries: {
      executor: 'constant-vus',
      vus: 20,
      duration: DURATION,
      exec: 'heavyQueryFlow',
    },
  },
  thresholds: {
    http_req_failed: ['rate<0.005'],
    http_req_duration: ['p(95)<500'],
    remake_server_5xx: ['count==0'],
  },
};

export function generalFlow() {
  const user = pickUser(__VU);
  const r1 = http.get(`${BASE_URL}/api/v1/user/ingredients/summary`, authParams(user, 'fridge', { kind: 'read' }));
  recordResponse(r1, 'ingredients_summary');

  const r2 = http.get(`${BASE_URL}/api/v1/user/notifications/summary`, authParams(user, 'fridge', { kind: 'read' }));
  recordResponse(r2, 'notifications_summary');

  sleep(1.5);
}

export function heavyQueryFlow() {
  const user = pickUser(__VU + 50);
  const month = kstCurrentMonth();

  const r1 = http.get(
    `${BASE_URL}/api/v1/user/shared-recipes/ranking?sort=popular&page=0&size=20`,
    authParams(user, 'shared_list', { kind: 'read', endpoint: 'shared_ranking' }),
  );
  recordResponse(r1, 'shared_ranking');

  const r2 = http.get(
    `${BASE_URL}/api/v1/user/expenses/patterns?month=${month}`,
    authParams(user, 'expense_pattern', { kind: 'read', endpoint: 'expenses_patterns' }),
  );
  recordResponse(r2, 'expenses_patterns');

  const r3 = http.get(
    `${BASE_URL}/api/v1/user/saved-recipes?filter=AVAILABLE&sort=SAVED_DESC&page=0&size=20`,
    authParams(user, 'saved_recipes', { kind: 'read', endpoint: 'saved_recipes_available' }),
  );
  recordResponse(r3, 'saved_recipes_available');

  sleep(1.5);
}
