import { Suspense } from "react";
import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";

import { MyRecipesContainer } from "./_components/MyRecipesContainer/MyRecipesContainer";

export const metadata: Metadata = {
  title: "나의 레시피",
  robots: { index: false },
};

/** p1.3.6 나의 레시피. nuqs(useSearchParams)를 쓰므로 Suspense 안에서 live 컨테이너를 그린다 */
export default function MyRecipesPage() {
  return (
    <PageTransition>
      <Suspense fallback={<MyRecipesContainer />}>
        <MyRecipesContainer live />
      </Suspense>
    </PageTransition>
  );
}
