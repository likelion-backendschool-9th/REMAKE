import { Suspense } from "react";
import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";

import { CustomRecipeResultRedirect } from "./_components/CustomRecipeResultRedirect/CustomRecipeResultRedirect";
import { RecipesContainer } from "./_components/RecipesContainer/RecipesContainer";

export const metadata: Metadata = {
  title: "레시피",
  robots: { index: false },
};

/** p4.1 레시피. nuqs(useSearchParams)를 쓰므로 Suspense 안에서 live 컨테이너를 그린다 */
export default function SavedRecipesPage() {
  return (
    <PageTransition>
      <Suspense fallback={<RecipesContainer />}>
        <CustomRecipeResultRedirect />
        <RecipesContainer live />
      </Suspense>
    </PageTransition>
  );
}
