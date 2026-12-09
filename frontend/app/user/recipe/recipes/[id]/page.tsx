import { Suspense } from "react";
import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";
import type { ClientEventProperties } from "@/lib/events";

import { RecipeDetailContainer } from "./_components/RecipeDetailContainer/RecipeDetailContainer";

type RecipeDetailOrigin = ClientEventProperties["recipe_detail_viewed"]["detail_origin"];

export const metadata: Metadata = {
  title: "레시피 상세",
  robots: { index: false },
};

type RecipeDetailPageProps = {
  params: Promise<{ id: string }>;
  searchParams: Promise<{ origin?: string | string[]; mealPlanSlotId?: string | string[] }>;
};

function parsePositiveInt(raw: string | string[] | undefined): number | null {
  const value = Array.isArray(raw) ? raw[0] : raw;
  return value && /^[1-9]\d*$/.test(value) ? Number(value) : null;
}

/** p4.1.1 레시피 상세. cacheComponents에서는 params·searchParams를 Suspense 안에서 읽는다(스켈레톤이 fallback) */
export default function RecipeDetailPage({ params, searchParams }: RecipeDetailPageProps) {
  return (
    <PageTransition>
      <Suspense fallback={<RecipeDetailContainer />}>
        <RecipeDetailContent params={params} searchParams={searchParams} />
      </Suspense>
    </PageTransition>
  );
}

async function RecipeDetailContent({ params, searchParams }: RecipeDetailPageProps) {
  const [{ id }, resolvedSearch] = await Promise.all([params, searchParams]);
  const recipeId = parsePositiveInt(id);
  const mealPlanSlotId = parsePositiveInt(resolvedSearch.mealPlanSlotId);
  const rawOrigin = Array.isArray(resolvedSearch.origin)
    ? resolvedSearch.origin[0]
    : resolvedSearch.origin;
  const detailOrigin: RecipeDetailOrigin =
    rawOrigin === "meal_plan" || mealPlanSlotId !== null ? "meal_plan" : "saved";

  return (
    <RecipeDetailContainer
      key={recipeId ?? "invalid"}
      recipeId={recipeId}
      detailOrigin={detailOrigin}
      mealPlanSlotId={mealPlanSlotId}
      live
    />
  );
}
