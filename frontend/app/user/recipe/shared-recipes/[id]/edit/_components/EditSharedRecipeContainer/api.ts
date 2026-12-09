import { api, unwrap } from "@/api/client";
import type { SharedRecipeUpdateResult } from "@/api/shared-recipes";

/** 작성자 수정(PATCH /user/shared-recipes/{id} multipart). image가 null이면 사진을 유지한다. */
export async function updateSharedRecipe({
  id,
  title,
  image,
}: {
  id: number;
  title: string;
  image: File | null;
}): Promise<SharedRecipeUpdateResult> {
  return unwrap(
    await api.PATCH("/api/v1/user/shared-recipes/{id}", {
      params: { path: { id } },
      body: {
        payload: { title },
        ...(image ? { image: image.name } : {}),
      },
      bodySerializer: () => {
        const body = new FormData();
        body.set("payload", new Blob([JSON.stringify({ title })], { type: "application/json" }));
        if (image) body.set("image", image);
        return body;
      },
    }),
  );
}
