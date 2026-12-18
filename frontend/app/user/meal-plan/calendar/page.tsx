import { Suspense } from "react";
import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";

import { MealPlanContainer } from "./_components/MealPlanContainer/MealPlanContainer";
import { MealPlanFromQuery } from "./_components/MealPlanFromQuery/MealPlanFromQuery";

export const metadata: Metadata = {
  title: "식단표",
  robots: { index: false },
};

/**
 * p5 식단표. 완료 알림에서 오면 ?mealPlanId=로 그 식단표의 시작일을 골라서 연다
 * (지난달~다다음달 달력에서 찾음). 주소 값은 브라우저에서 읽어(MealPlanFromQuery) 화면을 정적으로 둔다
 */
export default function MealPlanPage() {
  return (
    <PageTransition>
      <Suspense fallback={<MealPlanContainer />}>
        <MealPlanFromQuery />
      </Suspense>
    </PageTransition>
  );
}
