/**
 * P1-2 (B2 재검증): 식단표 대기열 동시 3개(#509) 처리량 검증
 *
 * - 10명의 서로 다른 계정이 동시에 POST /api/v1/user/meal-plans/generate 를 호출한다.
 * - API는 즉시 202 Accepted 를 반환하고, 백엔드 mealPlanTaskExecutor(동시 3개)가 비동기로 처리한다.
 * - 실행 후 DB에서 10건의 생성~완료 소요 시간(최대 대기 시간)을 확인한다.
 */
import http from 'k6/http';
import { BASE_URL, authParams, futureDate, pickUser, recordResponse } from './lib/common.js';

const VUS = Number(__ENV.VUS || 10);

export const options = {
  scenarios: {
    meal_plan_burst: {
      executor: 'per-vu-iterations',
      vus: VUS,
      iterations: 1,
      maxDuration: '60s',
    },
  },
  thresholds: {
    http_req_failed: ['rate==0'],
    http_req_duration: ['p(95)<500'],
    remake_server_5xx: ['count==0'],
  },
};

export default function () {
  // 80번 이후 계정 사용 (다른 테스트와 겹치지 않게)
  const user = pickUser(__VU + 80);
  const res = http.post(
    `${BASE_URL}/api/v1/user/meal-plans/generate`,
    JSON.stringify({
      startDate: futureDate(10),
      purpose: 'BALANCED',
      mealTypes: ['BREAKFAST'],
      servings: 2,
      overwrite: true,
    }),
    authParams(user, 'meal_plan_setup', { endpoint: 'meal_plan_generate', kind: 'ai_async' }),
  );
  recordResponse(res, 'meal_plan_generate', [202]);
}
