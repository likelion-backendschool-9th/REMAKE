/**
 * P2-1 (로컬 기준선) / P3-1 (공용 운영 서버 안전 스모크 기준선)
 *
 * - VU 1~3으로 핵심 조회 API 12종의 단일·소수 요청 응답 시간 기준선을 측정한다.
 * - AI/OCR·결제·데이터 변경 API는 호출하지 않는다.
 * - 공용 운영 서버 보호를 위해 abortOnFail 킬스위치가 기본 활성화되어 있다.
 */
import http from 'k6/http';
import { sleep } from 'k6';
import {
  BASE_URL,
  authParams,
  kstCurrentMonth,
  pickUser,
  recordResponse,
} from './lib/common.js';

const VUS = Number(__ENV.VUS || 2);
const DURATION = __ENV.DURATION || '45s';

export const options = {
  vus: VUS,
  duration: DURATION,
  thresholds: {
    http_req_failed: [{ threshold: 'rate<0.02', abortOnFail: true, delayAbortEval: '10s' }],
    http_req_duration: [{ threshold: 'p(95)<2000', abortOnFail: true, delayAbortEval: '10s' }],
    remake_server_5xx: ['count==0'],
  },
};

export default function () {
  const user = pickUser(__VU);
  const month = kstCurrentMonth();

  const endpoints = [
    ['profile', '/api/v1/user/profile', 'settings'],
    ['quotas', '/api/v1/user/usage-quotas', 'recipe_home'],
    ['ingredients_summary', '/api/v1/user/ingredients/summary', 'fridge'],
    ['ingredients_list', '/api/v1/user/ingredients', 'fridge'],
    ['categories', '/api/v1/user/ingredient-categories', 'fridge'],
    ['receipts_month', `/api/v1/user/receipts?month=${month}`, 'receipt_list'],
    ['expenses_patterns', `/api/v1/user/expenses/patterns?month=${month}`, 'expense_pattern'],
    ['saved_recipes', '/api/v1/user/saved-recipes?filter=ALL&sort=SAVED_DESC&page=0&size=20', 'saved_recipes'],
    ['meal_calendar', `/api/v1/user/meal-plans/calendar?month=${month}`, 'meal_plan'],
    ['notifications_summary', '/api/v1/user/notifications/summary', 'fridge'],
    ['cart_items', '/api/v1/user/cart-items', 'cart'],
    ['shared_weekly_top', '/api/v1/user/shared-recipes/weekly-top', 'shared_list'],
    ['shared_ranking_popular', '/api/v1/user/shared-recipes/ranking?sort=popular&page=0&size=20', 'shared_list'],
  ];

  for (const [name, path, screen] of endpoints) {
    const res = http.get(`${BASE_URL}${path}`, authParams(user, screen, { endpoint: name, kind: 'read' }));
    recordResponse(res, name, [200]);
  }

  // 13개 API 호출 후 7초 대기 -> 계정당 분당 약 110회로 Rate Limit(120/min) 이내 유지
  sleep(7);
}
