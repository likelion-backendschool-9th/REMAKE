// 1·2차 테스트 만족도 질문 12개(#441). 코드는 서버(SatisfactionQuestion)와 같고, 1차·2차가 같은 코드를 쓴다.
// 문구는 2026-12-01 준호님이 정했고, 과제 순서는 AI 레시피 → 영수증 → 식단표다(2026-12-01 사용자 결정, Figma 별점 페이지와 같음).
// 서버는 코드와 점수 범위(1~5)만 검사한다.

export type SatisfactionGroup = {
  id: "receipt" | "recipe" | "meal";
  title: string;
  questions: readonly { code: string; text: string; hint?: string }[];
};

export const SATISFACTION_GROUPS: readonly SatisfactionGroup[] = [
  {
    id: "recipe",
    title: "AI 레시피",
    questions: [
      { code: "recipe_start", text: "레시피를 만드는 화면까지 가는 길이 쉬웠어요" },
      { code: "recipe_fridge", text: "내 냉장고에 있는 재료로 만든 요리로 보였어요" },
      { code: "recipe_steps", text: "재료 양과 만드는 순서를 따라 할 수 있을 것 같아요" },
      { code: "recipe_wait", text: "결과가 나올 때까지 기다린 시간이 괜찮았어요" },
    ],
  },
  {
    id: "receipt",
    title: "영수증 스캔 하기",
    questions: [
      { code: "receipt_read", text: "영수증에서 재료 이름을 잘 읽어 냈어요" },
      { code: "receipt_amount", text: "수량과 단위가 실제 구매와 비슷했어요" },
      { code: "receipt_fix", text: "틀린 항목을 고치거나 빼기가 쉬웠어요" },
      { code: "receipt_fridge", text: "등록한 재료가 냉장고에 들어간 걸 알 수 있었어요" },
    ],
  },
  {
    id: "meal",
    title: "AI 식단표",
    questions: [
      { code: "meal_setup", text: "기간, 끼니, 목적을 고르는 화면이 이해됐어요" },
      {
        code: "meal_notice",
        text: "식단이 만들어졌다는 걸 알림으로 알 수 있었어요",
        hint: "식단 완성 알림을 확인한 뒤에 답해 주세요",
      },
      { code: "meal_fit", text: "나온 식단이 내 냉장고 재료와 고른 목적에 맞아요" },
      { code: "meal_open", text: "날짜를 눌러 그 끼니의 요리를 볼 수 있었어요" },
    ],
  },
];

/** 척도 1~5의 뜻. 화면에 한 번만 보여 준다 */
export const SATISFACTION_SCALE = [
  { score: 1, label: "전혀 아니에요" },
  { score: 2, label: "아니에요" },
  { score: 3, label: "보통이에요" },
  { score: 4, label: "그래요" },
  { score: 5, label: "아주 그래요" },
] as const;

export const SATISFACTION_QUESTION_COUNT = SATISFACTION_GROUPS.reduce(
  (sum, group) => sum + group.questions.length,
  0,
);
