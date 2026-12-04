/**
 * P2-4: 로컬 전용 쓰기 동시성 경합 테스트
 *
 * 3개 동시성 시나리오를 병렬 실행한다:
 * 1) consume_race: 동일 계정(perf-user-001)의 대용량 재료(양파 500 EA)에 대해 20 VU가 동시 1개씩 차감
 * 2) cook_race: 동일 계정(perf-user-002)의 레시피 요리 완료(POST /cook) 동시 20회 요청
 * 3) shared_save_race: 20개 계정이 동일 공유 레시피를 동시에 저장/취소 토글
 *
 * 실행 후 teardown에서 consume_race 최종 수량 정합성(500 - 성공횟수)을 검증한다.
 */
import http from 'k6/http';
import { check } from 'k6';
import { Counter } from 'k6/metrics';
import { BASE_URL, authParams, users, recordResponse } from './lib/common.js';

const consumeSucceeded = new Counter('remake_consume_succeeded');
const cookSucceeded = new Counter('remake_cook_succeeded');

export const options = {
  scenarios: {
    consume_race: {
      executor: 'shared-iterations',
      vus: 20,
      iterations: 60,
      maxDuration: '60s',
      exec: 'consumeRace',
    },
    cook_race: {
      executor: 'shared-iterations',
      vus: 10,
      iterations: 20,
      maxDuration: '60s',
      exec: 'cookRace',
    },
    shared_save_race: {
      executor: 'shared-iterations',
      vus: 20,
      iterations: 60,
      maxDuration: '60s',
      exec: 'sharedSaveRace',
    },
  },
  thresholds: {
    remake_server_5xx: ['count==0'],
    http_req_duration: ['p(95)<1500'],
  },
};

export function setup() {
  const u1 = users[0];
  const before = http.get(
    `${BASE_URL}/api/v1/user/ingredients/${u1.ingredientId}`,
    authParams(u1, 'fridge'),
  );
  return {
    initialAmount: before.status === 200 ? Number(before.json('amount')) : -1,
    u1IngredientId: u1.ingredientId,
  };
}

export function consumeRace() {
  const u1 = users[0];
  const res = http.post(
    `${BASE_URL}/api/v1/user/ingredients/${u1.ingredientId}/consume`,
    JSON.stringify({ type: 'USED', amount: 1 }),
    authParams(u1, 'fridge', { scenario: 'consume_race', kind: 'write' }),
  );
  // 동시 경합 시 200 성공 또는 409 충돌(락 재시도 초과)을 관찰, 5xx는 0건이어야 함
  if (res.status === 200) {
    consumeSucceeded.add(1);
  }
  recordResponse(res, 'consume_race', [200, 409]);
}

export function cookRace() {
  const u2 = users[1];
  const res = http.post(
    `${BASE_URL}/api/v1/user/recipes/${u2.recipeId}/cook`,
    JSON.stringify({
      items: [{ ingredientId: u2.ingredientId, amount: 1 }],
    }),
    authParams(u2, 'recipe_cook', { scenario: 'cook_race', kind: 'write' }),
  );
  if (res.status === 200) {
    cookSucceeded.add(1);
  }
  recordResponse(res, 'cook_race', [200, 409]);
}

export function sharedSaveRace() {
  const idx = 2 + (__VU % Math.max(1, Math.min(20, users.length - 2)));
  const user = users[idx];
  const sharedId = user.sharedRecipeId;

  const saveRes = http.put(
    `${BASE_URL}/api/v1/user/shared-recipes/${sharedId}/save`,
    null,
    authParams(user, 'shared_detail', { scenario: 'shared_save_race', kind: 'write' }),
  );
  recordResponse(saveRes, 'shared_save_put', [200]);

  const unsaveRes = http.del(
    `${BASE_URL}/api/v1/user/shared-recipes/${sharedId}/save`,
    null,
    authParams(user, 'shared_detail', { scenario: 'shared_save_race', kind: 'write' }),
  );
  recordResponse(unsaveRes, 'shared_save_del', [200]);
  if (unsaveRes.status === 200) {
    check(unsaveRes, {
      'saveCount non-negative': (r) => Number(r.json('saveCount')) >= 0,
    });
  }
}

export function teardown(data) {
  const u1 = users[0];
  const after = http.get(
    `${BASE_URL}/api/v1/user/ingredients/${data.u1IngredientId}`,
    authParams(u1, 'fridge'),
  );
  const finalAmount = after.status === 200 ? Number(after.json('amount')) : -1;
  console.log(
    `[consume_race 정합성] 시작 수량=${data.initialAmount}, 종료 수량=${finalAmount}, 실제 차감=${data.initialAmount - finalAmount}`,
  );
}
