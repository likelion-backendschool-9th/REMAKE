import { Suspense } from "react";
import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";

import { MealPlanContainer } from "./_components/MealPlanContainer/MealPlanContainer";

export const metadata: Metadata = {
  title: "식단표",
  robots: { index: false },
};

/**
 * p5 식단표. 완료 알림에서 오면 ?mealPlanId=로 그 식단표의 시작일을 골라서 연다
 * (지난달~다다음달 달력에서 찾음). cacheComponents에서는 searchParams를 Suspense 안에서 읽는다.
 */
export default function MealPlanPage({
  searchParams,
}: {
  searchParams: Promise<{ mealPlanId?: string | string[] }>;
}) {
  return (
    <PageTransition>
      <Suspense fallback={<MealPlanContainer />}>
        <MealPlanContent searchParams={searchParams} />
      </Suspense>
    </PageTransition>
  );
}

async function MealPlanContent({
  searchParams,
}: {
  searchParams: Promise<{ mealPlanId?: string | string[] }>;
}) {
  const { mealPlanId } = await searchParams;
  const raw = Array.isArray(mealPlanId) ? mealPlanId[0] : mealPlanId;
  // 양의 정수가 아니면 무시하고 오늘을 고른다
  const focusMealPlanId = raw && /^[1-9]\d*$/.test(raw) ? Number(raw) : null;
  return <MealPlanContainer live focusMealPlanId={focusMealPlanId} />;
}
