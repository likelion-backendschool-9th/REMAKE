import { Suspense } from "react";
import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";

import { ShareRecipeContainer } from "./_components/ShareRecipeContainer/ShareRecipeContainer";

export const metadata: Metadata = {
  title: "레시피 공유하기",
  robots: { index: false },
};

type Props = { searchParams: Promise<{ recipeId?: string | string[] }> };

export default function ShareRecipePage({ searchParams }: Props) {
  return (
    <PageTransition>
      <Suspense fallback={<ShareRecipeContainer />}>
        <Content searchParams={searchParams} />
      </Suspense>
    </PageTransition>
  );
}

async function Content({ searchParams }: Props) {
  const raw = (await searchParams).recipeId;
  const id =
    typeof raw === "string" && /^[1-9]\d*$/.test(raw) && Number.isSafeInteger(Number(raw))
      ? Number(raw)
      : null;
  return <ShareRecipeContainer key={id ?? "invalid"} recipeId={id} live />;
}
