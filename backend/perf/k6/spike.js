/**
 * P2-3: 로컬 운영 스펙(mem_limit: 2g) 스파이크 & 한계점(Breaking Point) 테스트
 *
 * - 평상시 VU 10 -> 급증 VU 100 -> 극한 VU 150 -> VU 10 회복 구간 측정
 * - 반드시 로컬 2GB Docker 환경에서만 실행한다 (공용 운영 서버 절대 금지).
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

const QUICK = __ENV.QUICK === 'true';

export const options = {
  stages: QUICK
    ? [
        { duration: '10s', target: 10 },
        { duration: '10s', target: 100 },
        { duration: '25s', target: 100 },
        { duration: '10s', target: 150 },
        { duration: '25s', target: 150 },
        { duration: '10s', target: 10 },
        { duration: '15s', target: 10 },
        { duration: '5s', target: 0 },
      ]
    : [
        { duration: '30s', target: 10 },
        { duration: '15s', target: 100 },
        { duration: '1m30s', target: 100 },
        { duration: '15s', target: 150 },
        { duration: '1m', target: 150 },
        { duration: '15s', target: 10 },
        { duration: '1m', target: 10 },
        { duration: '10s', target: 0 },
      ],
  thresholds: {
    http_req_failed: ['rate<0.01'],
    http_req_duration: ['p(95)<1500'],
    remake_server_5xx: ['count<50'],
  },
};

export default function () {
  const user = pickUser(__VU);
  const month = kstCurrentMonth();

  const r1 = http.get(`${BASE_URL}/api/v1/user/ingredients`, authParams(user, 'fridge', { kind: 'read', endpoint: 'ingredients_list' }));
  recordResponse(r1, 'ingredients_list');

  const r2 = http.get(`${BASE_URL}/api/v1/user/shared-recipes/ranking?sort=popular&page=0&size=20`, authParams(user, 'shared_list', { kind: 'read', endpoint: 'shared_ranking' }));
  recordResponse(r2, 'shared_ranking');

  const r3 = http.get(`${BASE_URL}/api/v1/user/meal-plans/calendar?month=${month}`, authParams(user, 'meal_plan', { kind: 'read', endpoint: 'meal_calendar' }));
  recordResponse(r3, 'meal_calendar');

  sleep(2);
}
