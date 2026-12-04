/**
 * 로컬 성능 테스트 전용 경량 Mock Gemini HTTP 서버 (외부 API 비용·한도 0)
 *
 * 요청 JSON을 판별해 3가지 AI/OCR 경로에 맞는 유효한 Gemini 응답을 지정된 지연 시간 후 반환한다:
 * 1) OCR (inlineData 포함): MOCK_OCR_DELAY_MS (기본 1500ms)
 * 2) OCR 미매칭 분류 (productName 배열 포함): 50ms -> "[]"
 * 3) 식단표 생성 (responseSchema에 slots 포함): MOCK_MEAL_PLAN_DELAY_MS (기본 5000ms)
 * 4) AI 레시피 생성 (그 외): MOCK_RECIPE_DELAY_MS (기본 2000ms)
 */
const http = require('http');

const PORT = Number(process.env.PORT || 9090);
const OCR_DELAY_MS = Number(process.env.MOCK_OCR_DELAY_MS || 1500);
const RECIPE_DELAY_MS = Number(process.env.MOCK_RECIPE_DELAY_MS || 2000);
const MEAL_PLAN_DELAY_MS = Number(process.env.MOCK_MEAL_PLAN_DELAY_MS || 5000);

let activeCount = 0;
let maxConcurrent = 0;

function geminiTextResponse(text) {
  return JSON.stringify({
    candidates: [
      {
        content: {
          role: 'model',
          parts: [{ text }],
        },
        finishReason: 'STOP',
      },
    ],
  });
}

function buildRecipeJson(reqObj) {
  let ing1 = { fridgeIngredientId: null, name: '양파', amount: 1, unit: 'EA', categoryCode: 'VEGETABLE' };
  let ing2 = { fridgeIngredientId: null, name: '계란', amount: 2, unit: 'EA', categoryCode: 'DAIRY_EGG' };
  try {
    const contents = reqObj.contents || [];
    const lastContent = contents[contents.length - 1];
    const userText = lastContent?.parts?.[0]?.text || '';
    const parsed = JSON.parse(userText);
    const fridge = parsed.fridgeIngredients || [];
    if (fridge.length >= 2) {
      ing1 = {
        fridgeIngredientId: fridge[0].ingredientId,
        name: fridge[0].name,
        amount: Math.min(Number(fridge[0].amount) || 1, 1),
        unit: fridge[0].unit || 'EA',
        categoryCode: null,
      };
      ing2 = {
        fridgeIngredientId: fridge[1].ingredientId,
        name: fridge[1].name,
        amount: Math.min(Number(fridge[1].amount) || 1, 1),
        unit: fridge[1].unit || 'EA',
        categoryCode: null,
      };
    }
  } catch (_) {}

  return JSON.stringify({
    title: `성능테스트 ${ing1.name} ${ing2.name} 볶음`,
    cookMinutes: 15,
    tips: '중불에서 빠르게 볶아 재료의 식감을 살립니다.',
    ingredients: [ing1, ing2],
    steps: [
      `${ing1.name}과 ${ing2.name}을 먹기 좋은 크기로 손질합니다.`,
      `팬에 ${ing1.name}을 넣고 중불에서 3분간 볶습니다.`,
      `${ing2.name}을 넣고 5분 더 볶아 익으면 불을 끕니다.`,
      `그릇에 담아 완성합니다.`,
    ],
  });
}

function buildMealPlanJson(reqObj) {
  let requestedSlots = [{ day: 1, mealType: 'BREAKFAST' }];
  let ing1 = { fridgeIngredientId: null, name: '양파', amount: 1, unit: 'EA', categoryCode: 'VEGETABLE' };
  let ing2 = { fridgeIngredientId: null, name: '계란', amount: 2, unit: 'EA', categoryCode: 'DAIRY_EGG' };
  try {
    const userText = reqObj.contents?.[0]?.parts?.[0]?.text || '';
    const parsed = JSON.parse(userText);
    if (Array.isArray(parsed.slots) && parsed.slots.length > 0) {
      requestedSlots = parsed.slots;
    }
    const fridge = parsed.fridgeIngredients || [];
    if (fridge.length >= 2) {
      ing1 = {
        fridgeIngredientId: fridge[0].ingredientId,
        name: fridge[0].name,
        amount: Math.min(Number(fridge[0].amount) || 1, 1),
        unit: fridge[0].unit || 'EA',
        categoryCode: null,
      };
      ing2 = {
        fridgeIngredientId: fridge[1].ingredientId,
        name: fridge[1].name,
        amount: Math.min(Number(fridge[1].amount) || 1, 1),
        unit: fridge[1].unit || 'EA',
        categoryCode: null,
      };
    }
  } catch (_) {}

  const slots = requestedSlots.map((s) => ({
    day: Number(s.day),
    mealType: s.mealType,
    title: `성능식단 ${s.day}일차 ${s.mealType} ${ing1.name}볶음`,
    cookMinutes: 15,
    tips: '간단하게 조리합니다.',
    ingredients: [ing1, ing2],
    steps: [
      `${ing1.name}과 ${ing2.name}을 손질합니다.`,
      `팬에 넣고 중불에서 5분간 볶아 완성합니다.`,
    ],
  }));
  return JSON.stringify({ slots });
}

const server = http.createServer((req, res) => {
  if (req.url === '/health') {
    res.writeHead(200, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify({ status: 'ok', activeCount, maxConcurrent }));
    return;
  }

  const chunks = [];
  req.on('data', (c) => chunks.push(c));
  req.on('end', () => {
    activeCount++;
    if (activeCount > maxConcurrent) maxConcurrent = activeCount;

    const raw = Buffer.concat(chunks).toString('utf8');
    let reqObj = {};
    try {
      reqObj = JSON.parse(raw);
    } catch (_) {}

    const hasInlineImage = raw.includes('"inlineData"');
    const isClassify = raw.includes('"productName"');
    const isMealPlan = Boolean(reqObj?.generationConfig?.responseSchema?.properties?.slots);

    let delayMs = RECIPE_DELAY_MS;
    let payloadText = '';

    if (hasInlineImage) {
      delayMs = OCR_DELAY_MS;
      payloadText =
        '상호: 이마트\n구매일: 2026-12-01 12:30\n품목명 수량 금액\n양파 1 3,000\n계란 1 5,000\n합계 8,000';
    } else if (isClassify) {
      delayMs = 50;
      payloadText = '[]';
    } else if (isMealPlan) {
      delayMs = MEAL_PLAN_DELAY_MS;
      payloadText = buildMealPlanJson(reqObj);
    } else {
      delayMs = RECIPE_DELAY_MS;
      payloadText = buildRecipeJson(reqObj);
    }

    setTimeout(() => {
      activeCount--;
      res.writeHead(200, { 'Content-Type': 'application/json; charset=utf-8' });
      res.end(geminiTextResponse(payloadText));
    }, delayMs);
  });
});

server.listen(PORT, '0.0.0.0', () => {
  console.log(
    `[perf-mock-gemini] listening on :${PORT} (ocr=${OCR_DELAY_MS}ms, recipe=${RECIPE_DELAY_MS}ms, mealPlan=${MEAL_PLAN_DELAY_MS}ms)`,
  );
});
