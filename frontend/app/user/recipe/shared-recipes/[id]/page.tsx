import { Suspense } from "react";
import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";
import type { ClientEventProperties } from "@/lib/events";

import { SharedRecipeDetailContainer } from "./_components/SharedRecipeDetailContainer/SharedRecipeDetailContainer";

export const metadata: Metadata = {
  title: "공유 레시피",
  robots: { index: false },
};

type Props = {
  params: Promise<{ id: string }>;
  searchParams: Promise<{ from?: string | string[]; rankBucket?: string | string[] }>;
};

export default function SharedRecipeDetailPage(props: Props) {
  return (
    <PageTransition>
      <Suspense fallback={<SharedRecipeDetailContainer />}>
        <Content {...props} />
      </Suspense>
    </PageTransition>
  );
}

async function Content({ params, searchParams }: Props) {
  const [{ id: raw }, search] = await Promise.all([params, searchParams]);
  const id = /^[1-9]\d*$/.test(raw) && Number.isSafeInteger(Number(raw)) ? Number(raw) : null;
  const from = search.from;
  const bucket = search.rankBucket;
  const viewContext: Omit<
    ClientEventProperties["shared_recipe_viewed"],
    "shared_recipe_id"
  > | null =
    from === "top3" || from === "ranking" || from === "search"
      ? {
          view_from: from,
          rank_bucket:
            bucket === "1-3" || bucket === "4-10" || bucket === "11-100" ? bucket : "none",
        }
      : null;
  return (
    <SharedRecipeDetailContainer
      key={id ?? "invalid"}
      sharedRecipeId={id}
      viewContext={viewContext}
      live
    />
  );
}
