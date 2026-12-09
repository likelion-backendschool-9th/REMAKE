import { useState } from "react";
import { useRouter } from "next/navigation";

import { useMutation, useQueryClient } from "@tanstack/react-query";

import { profileKeys } from "@/api/profile";
import { useExcludedIngredientsQuery } from "@/hooks/profile";
import { useResetOnHide } from "@/hooks/useResetOnHide";
import type { AllergenCode } from "@/lib/allergens";
import { getErrorMessage } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import { showFlashToast } from "@/lib/flash-toast";
import { replaceBack } from "@/lib/nav-transition";
import { SETTINGS_HREF } from "@/lib/navigation";

import { toggleAllergen } from "../../../../_components/AllergenSelector/AllergenSelector";
import { replaceExcludedIngredients } from "./api";

const EXCLUDED_PATH = "/user/setting/excluded-ingredients";

/**
 * 제외 재료 저장(API 8). 응답 코드를 캐시에 넣고, 프로필의 제외 재료 수가 바뀌므로 프로필도 다시 받는다
 */
function useReplaceExcludedIngredientsMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    mutationFn: replaceExcludedIngredients,
    onSuccess: (data) => {
      queryClient.setQueryData(profileKeys.excludedIngredients, data);
      return queryClient.invalidateQueries({ queryKey: profileKeys.all, exact: true });
    },
  });
}

/** 지금 저장된 제외 재료(API 7). 실제 화면만 받는다 */
export function useExcludedIngredientsContainer({ live }: { live: boolean }) {
  const query = useExcludedIngredientsQuery({ enabled: live });
  return {
    /** 받은 값. 받기 전·실패면 undefined */
    savedCodes: query.data?.allergenCodes,
    /** 처음부터 받지 못함. 전에 받은 값이 있으면 그 값을 그대로 보이므로 null */
    loadError:
      query.isError && !query.data
        ? { message: getErrorMessage(query.error), retry: () => void query.refetch() }
        : null,
  };
}

/**
 * 선택과 저장(API 8, 성공하면 E15 후 설정으로 돌아감).
 * 떠난 화면은 숨겨진 채 남으므로(cacheComponents의 Activity), 저장에 성공했으면 숨겨질 때 저장 상태를 지우고 선택을 저장된 값으로
 * 맞춘다. 그러지 않으면 다시 들어왔을 때 성공 상태가 남아 버튼이 로딩으로 굳는다(#710).
 */
export function useExcludedIngredientsForm({
  initialSelected,
  live,
}: {
  initialSelected: AllergenCode[];
  live: boolean;
}) {
  const router = useRouter();
  const replaceExcluded = useReplaceExcludedIngredientsMutation();
  const [selected, setSelected] = useState<ReadonlySet<AllergenCode>>(
    () => new Set(initialSelected),
  );
  // initialSelected는 저장 응답으로 바뀐 API 7 캐시 값이다
  const resetAfterLeave = useResetOnHide(() => {
    replaceExcluded.reset();
    setSelected(new Set(initialSelected));
  });

  const save = () => {
    if (!live) return;
    const allergenCodes = [...selected];
    replaceExcluded.mutate(
      { allergenCodes },
      {
        onSuccess: () => {
          track("excluded_ingredients_updated", { excluded_count: allergenCodes.length });
          resetAfterLeave();
          replaceBack(router, SETTINGS_HREF);
        },
        onError: (error) => {
          trackErrorShown(error);
          showFlashToast(getErrorMessage(error), "error", EXCLUDED_PATH);
        },
      },
    );
  };

  return {
    selected,
    toggle: (code: AllergenCode) => setSelected((prev) => toggleAllergen(prev, code)),
    save,
    /** 성공 뒤 설정으로 옮겨 갈 때까지 다시 누르지 못하게 한다 */
    isSaving: replaceExcluded.isPending || replaceExcluded.isSuccess,
  };
}
