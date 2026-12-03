/**
 * AI 레시피 생성 동시 지연 시 HikariCP 커넥션 풀 & 일반 API 응답 격리 검증
 *
 * - ai_workers (15 VU): POST /api/v1/user/recipes/generate (Mock Gemini 2초 지연) 동시 호출
 * - normal_readers (20 VU): 동시에 GET /api/v1/user/ingredients/summary + /ingredients 호출
 * - 목표: AI 호출이 트랜잭션 밖에서 수행되어, HikariCP(10개) 고갈 없이 일반 조회 p95 < 200ms 유지
 */
import http from 'k6/http';
import { sleep } from 'k6';
import { BASE_URL, authParams, pickUser, recordResponse } from './lib/common.js';

export const options = {
  scenarios: {
    ai_workers: {
      executor: 'per-vu-iterations',
      vus: 15,
      iterations: 2,
      maxDuration: '60s',
      exec: 'generateRecipe',
    },
    normal_readers: {
      executor: 'constant-vus',
      vus: 20,
      duration: '15s',
      exec: 'normalRead',
    },
  },
  thresholds: {
    'http_req_duration{kind:read}': ['p(95)<200'],
    'http_req_failed{kind:read}': ['rate==0'],
    remake_server_5xx: ['count==0'],
  },
};

export function generateRecipe() {
  const user = pickUser(__VU);
  const res = http.post(
    `${BASE_URL}/api/v1/user/recipes/generate`,
    JSON.stringify({ mode: 'QUICK' }),
    authParams(user, 'recipe_generate', { endpoint: 'recipe_generate', kind: 'ai' }),
  );
  recordResponse(res, 'recipe_generate', [201]);
}

export function normalRead() {
  const user = pickUser(__VU + 30);
  const r1 = http.get(
    `${BASE_URL}/api/v1/user/ingredients/summary`,
    authParams(user, 'fridge', { endpoint: 'ingredients_summary', kind: 'read' }),
  );
  recordResponse(r1, 'ingredients_summary', [200]);

  const r2 = http.get(
    `${BASE_URL}/api/v1/user/ingredients`,
    authParams(user, 'fridge', { endpoint: 'ingredients_list', kind: 'read' }),
  );
  recordResponse(r2, 'ingredients_list', [200]);

  sleep(0.5);
}
