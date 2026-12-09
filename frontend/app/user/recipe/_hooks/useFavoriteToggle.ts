"use client";

import { useState } from "react";

import { getErrorMessage } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import { useToggleFavoriteMutation } from "@/lib/queries/recipes";

import type { FavoriteTarget } from "../_lib/saved-recipe-list";

/**
 * 목록 별로 즐겨찾기 켜고 끄기(API 36·37, E77 recipe_favorited). 레시피 홈 저장 목록과 나의 레시피가 같이 쓴다.
 * 요청 중인 레시피는 pendingFavoriteIds에 두어 같은 별을 겹쳐 누르지 못하게 한다. 실패하면 onError로 문구를 넘긴다.
 */
export function useFavoriteToggle(onError: (message: string) => void) {
  const toggleFavoriteMutation = useToggleFavoriteMutation();
  const [pendingFavoriteIds, setPendingFavoriteIds] = useState<ReadonlySet<number>>(
    () => new Set(),
  );

  const toggleFavorite = (target: FavoriteTarget) => {
    if (pendingFavoriteIds.has(target.recipeId)) return;
    setPendingFavoriteIds((prev) => new Set(prev).add(target.recipeId));

    // 저장 목록·공유한 글 목록 캐시는 훅이 요청마다 고친다. 다른 별을 연달아 눌러도 요청마다 이벤트·오류 토스트·처리 중 표시를
    // 정리하도록 mutate의 개별 콜백(마지막 요청 것만 실행) 대신 요청마다 돌아오는 mutateAsync를 쓴다
    void toggleFavoriteMutation
      .mutateAsync({ recipeId: target.recipeId, favorite: !target.favorite })
      .then((data) => {
        track("recipe_favorited", { is_favorite: data.favorite });
      })
      .catch((error: unknown) => {
        trackErrorShown(error);
        onError(getErrorMessage(error));
      })
      .finally(() => {
        setPendingFavoriteIds((prev) => {
          const next = new Set(prev);
          next.delete(target.recipeId);
          return next;
        });
      });
  };

  return { pendingFavoriteIds, toggleFavorite };
}
