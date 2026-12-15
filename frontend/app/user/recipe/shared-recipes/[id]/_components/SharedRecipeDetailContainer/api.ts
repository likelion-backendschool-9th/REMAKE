import { api, unwrap } from "@/api/client";
import type { SharedReportReason } from "@/api/shared-recipes";

/**
 * 공유 레시피 저장(PUT)·저장 취소(DELETE /user/shared-recipes/{id}/save).
 * 두 응답의 모양을 맞추려고 없는 쪽 개수(cartAddedCount·cartRemovedCount)는 0으로 채운다
 */
export async function setSharedRecipeSaved(id: number, saved: boolean) {
  const params = { path: { id } };
  return saved
    ? {
        ...unwrap(await api.PUT("/api/v1/user/shared-recipes/{id}/save", { params })),
        cartRemovedCount: 0,
      }
    : {
        ...unwrap(await api.DELETE("/api/v1/user/shared-recipes/{id}/save", { params })),
        cartAddedCount: 0,
      };
}

/** 공유 레시피 신고(POST /user/shared-recipes/{id}/reports) */
export async function reportSharedRecipe(id: number, reason: SharedReportReason): Promise<void> {
  unwrap(
    await api.POST("/api/v1/user/shared-recipes/{id}/reports", {
      params: { path: { id } },
      body: { reason },
    }),
  );
}

/** 작성자 삭제(DELETE /user/shared-recipes/{id}, 204) */
export async function deleteSharedRecipe(id: number): Promise<void> {
  unwrap(
    await api.DELETE("/api/v1/user/shared-recipes/{id}", {
      params: { path: { id } },
    }),
  );
}
