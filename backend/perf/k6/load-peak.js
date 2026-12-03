/**
 * P2-2: 로컬 운영 스펙(mem_limit: 2g) 점진 피크 부하 테스트
 *
 * - VU 10 -> 30 -> 50으로 단계적 상승 (QUICK=true 시 각 단계 단축 리허설)
 * - 조회 80% + 순환 쓰기(등록->수정->삭제) 20% 혼합으로 실제 서비스 트래픽 모사
 * - VU별 서로 다른 테스트 계정 토큰을 사용하여 회원당 분당 120회 Rate Limit 왜곡 방지
 */
import http from 'k6/http';
import { sleep } from 'k6';
import {
  BASE_URL,
  authParams,
  futureDate,
  kstCurrentMonth,
  pickUser,
  recordResponse,
} from './lib/common.js';

const QUICK = __ENV.QUICK === 'true';

export const options = {
  stages: QUICK
    ? [
        { duration: '15s', target: 10 },
        { duration: '25s', target: 30 },
        { duration: '25s', target: 50 },
        { duration: '10s', target: 0 },
      ]
    : [
        { duration: '30s', target: 10 },
        { duration: '1m30s', target: 10 },
        { duration: '30s', target: 30 },
        { duration: '2m', target: 30 },
        { duration: '30s', target: 50 },
        { duration: '2m', target: 50 },
        { duration: '20s', target: 0 },
      ],
  thresholds: {
    http_req_failed: [{ threshold: 'rate<0.005', abortOnFail: true, delayAbortEval: '15s' }],
    'http_req_duration{kind:read}': ['p(95)<500'],
    'http_req_duration{kind:write}': ['p(95)<1000'],
    remake_server_5xx: ['count==0'],
  },
};

export default function () {
  const user = pickUser(__VU);
  const month = kstCurrentMonth();
  const roll = Math.random();

  if (roll < 0.8) {
    // 조회 80%
    const r1 = http.get(`${BASE_URL}/api/v1/user/ingredients/summary`, authParams(user, 'fridge', { kind: 'read', endpoint: 'ingredients_summary' }));
    recordResponse(r1, 'ingredients_summary');

    const r2 = http.get(`${BASE_URL}/api/v1/user/ingredients`, authParams(user, 'fridge', { kind: 'read', endpoint: 'ingredients_list' }));
    recordResponse(r2, 'ingredients_list');

    const r3 = http.get(`${BASE_URL}/api/v1/user/shared-recipes/ranking?sort=popular&page=0&size=20`, authParams(user, 'shared_list', { kind: 'read', endpoint: 'shared_ranking' }));
    recordResponse(r3, 'shared_ranking');

    const r4 = http.get(`${BASE_URL}/api/v1/user/expenses/patterns?month=${month}`, authParams(user, 'expense_pattern', { kind: 'read', endpoint: 'expenses_patterns' }));
    recordResponse(r4, 'expenses_patterns');

    const r5 = http.get(`${BASE_URL}/api/v1/user/saved-recipes?filter=ALL&sort=SAVED_DESC&page=0&size=20`, authParams(user, 'saved_recipes', { kind: 'read', endpoint: 'saved_recipes' }));
    recordResponse(r5, 'saved_recipes');
  } else {
    // 쓰기 20% (등록 -> 수정 -> 삭제로 데이터 누적 방지)
    const createBody = JSON.stringify({
      name: `부하재료${__VU}_${__ITER}`,
      categoryCode: 'VEGETABLE',
      storage: 'FRIDGE',
      expirationDate: futureDate(7),
      amount: 2,
      price: 3000,
    });
    const created = http.post(
      `${BASE_URL}/api/v1/user/ingredients`,
      createBody,
      authParams(user, 'ingredient_add', { kind: 'write', endpoint: 'ingredient_create' }),
    );
    recordResponse(created, 'ingredient_create', [201]);

    if (created.status === 201) {
      const id = created.json('id');
      const patched = http.patch(
        `${BASE_URL}/api/v1/user/ingredients/${id}`,
        JSON.stringify({ amount: 3 }),
        authParams(user, 'ingredient_edit', { kind: 'write', endpoint: 'ingredient_patch' }),
      );
      recordResponse(patched, 'ingredient_patch', [200]);

      const deleted = http.del(
        `${BASE_URL}/api/v1/user/ingredients/${id}`,
        null,
        authParams(user, 'fridge', { kind: 'write', endpoint: 'ingredient_delete' }),
      );
      recordResponse(deleted, 'ingredient_delete', [204]);
    }
  }

  // 계정당 분당 120회 한도 안에서 자연스러운 사용자 체류 간격 유지
  sleep(3);
}
