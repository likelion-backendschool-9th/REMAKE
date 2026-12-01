import { Suspense } from "react";
import type { Metadata } from "next";

import { EditSharedRecipeContainer } from "./_components/EditSharedRecipeContainer/EditSharedRecipeContainer";

export const metadata: Metadata = {
  title: "레시피 공유하기",
  robots: { index: false },
};

type Props = { params: Promise<{ id: string }> };

export default function EditSharedRecipePage(props: Props) {
  return (
    <Suspense fallback={<EditSharedRecipeContainer />}>
      <Content {...props} />
    </Suspense>
  );
}

async function Content({ params }: Props) {
  const raw = (await params).id;
  const id = /^[1-9]\d*$/.test(raw) && Number.isSafeInteger(Number(raw)) ? Number(raw) : null;
  return <EditSharedRecipeContainer key={id ?? "invalid"} sharedRecipeId={id} live />;
}
