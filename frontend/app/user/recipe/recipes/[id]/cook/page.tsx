import { Suspense } from "react";
import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";

import { CookContainer } from "./_components/CookContainer/CookContainer";

export const metadata: Metadata = {
  title: "재료 차감",
  robots: { index: false },
};

type CookPageProps = {
  params: Promise<{ id: string }>;
  searchParams: Promise<{ mealPlanSlotId?: string | string[] }>;
};

function parsePositiveInt(raw: string | string[] | undefined): number | null {
  const value = Array.isArray(raw) ? raw[0] : raw;
  return value && /^[1-9]\d*$/.test(value) ? Number(value) : null;
}

/** p4.1.1.2 레시피 사용 후 재료 차감. cacheComponents에서는 params·searchParams를 Suspense 안에서 읽는다(스켈레톤이 fallback) */
export default function CookPage({ params, searchParams }: CookPageProps) {
  return (
    <PageTransition>
      <Suspense fallback={<CookContainer />}>
        <CookContent params={params} searchParams={searchParams} />
      </Suspense>
    </PageTransition>
  );
}

async function CookContent({ params, searchParams }: CookPageProps) {
  const [{ id }, resolvedSearch] = await Promise.all([params, searchParams]);
  const recipeId = parsePositiveInt(id);
  const mealPlanSlotId = parsePositiveInt(resolvedSearch.mealPlanSlotId);

  return (
    <CookContainer
      key={recipeId ?? "invalid"}
      recipeId={recipeId}
      mealPlanSlotId={mealPlanSlotId}
      live
    />
  );
}
