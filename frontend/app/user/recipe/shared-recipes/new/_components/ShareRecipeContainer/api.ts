import { api, unwrap } from "@/api/client";

/** 레시피 공유 작성(POST /user/shared-recipes multipart: payload JSON + image) */
export async function publishSharedRecipe({
  recipeId,
  title,
  image,
}: {
  recipeId: number;
  title: string;
  image: File;
}) {
  return unwrap(
    await api.POST("/api/v1/user/shared-recipes", {
      body: { payload: { recipeId, title }, image: image.name },
      bodySerializer: () => {
        const body = new FormData();
        body.set("image", image);
        body.set(
          "payload",
          new Blob([JSON.stringify({ recipeId, title })], { type: "application/json" }),
        );
        return body;
      },
    }),
  );
}
