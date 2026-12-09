import { Suspense } from "react";
import type { Metadata } from "next";

import { PageTransition } from "@/components/PageTransition/PageTransition";

import { EditSharedRecipeContainer } from "./_components/EditSharedRecipeContainer/EditSharedRecipeContainer";

export const metadata: Metadata = {
  title: "레시피 수정하기",
  robots: { index: false },
};

type Props = { params: Promise<{ id: string }> };

export default function EditSharedRecipePage(props: Props) {
  return (
    <PageTransition>
      <Suspense fallback={<EditSharedRecipeContainer />}>
        <Content {...props} />
      </Suspense>
    </PageTransition>
  );
}

async function Content({ params }: Props) {
  const raw = (await params).id;
  const id = /^[1-9]\d*$/.test(raw) && Number.isSafeInteger(Number(raw)) ? Number(raw) : null;
  return <EditSharedRecipeContainer key={id ?? "invalid"} sharedRecipeId={id} live />;
}
