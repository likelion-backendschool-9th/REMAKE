import { useEffect, useId, useRef, useState } from "react";
import { useRouter } from "next/navigation";

import { zodResolver } from "@hookform/resolvers/zod";
import {
  type InfiniteData,
  type QueryClient,
  useMutation,
  useQueryClient,
} from "@tanstack/react-query";
import { useForm, useWatch } from "react-hook-form";
import { z } from "zod";

import type { SharedRecipeAccess } from "@/api/shared-recipe-access";
import {
  cacheSharedRecipeDenial,
  sharedPhotoUrl,
  type SharedRankingData,
  type SharedRecipeData,
  sharedRecipeKeys,
  type SharedRecipeUpdateResult,
  type WeeklyTopData,
} from "@/api/shared-recipes";
import { useSharedRecipeQuery } from "@/hooks/shared-recipes";
import { useTimedToast } from "@/hooks/useTimedToast";
import { getErrorMessageByCode } from "@/lib/error-messages";
import { trackErrorShown } from "@/lib/events";
import { replaceBack } from "@/lib/nav-transition";

import type { RecipeContent } from "../../../../../_lib/recipe";
import { sharedRecipePath } from "../../../../../_lib/recipe";
import { PhotoProcessingError, processSharedPhoto } from "../../../../_lib/process-photo";
import { getSharedErrorMessage } from "../../../../_lib/shared-feedback";
import { type SharedRecipeDetail, toSharedRecipeDetail } from "../../../_lib/shared-recipe-detail";
import { updateSharedRecipe } from "./api";

/** 제목 최대 길이: 공유 작성과 같음. 다듬기 전 UTF-16 100자 */
export const TITLE_MAX_LENGTH = 100;
const titleSchema = z.object({
  title: z
    .string()
    .max(TITLE_MAX_LENGTH, "제목은 100자 이하로 입력해 주세요")
    .refine((value) => value.trim().length > 0, "제목을 입력해 주세요"),
});

/** 고친 제목·사진을 TOP 3·랭킹 목록 캐시에도 바로 반영한다 */
function patchSharedRecipeLists(
  queryClient: QueryClient,
  id: number,
  patch: Pick<SharedRecipeUpdateResult, "title" | "imageUrl">,
) {
  const imageUrl = sharedPhotoUrl(patch.imageUrl);
  queryClient.setQueriesData<WeeklyTopData>({ queryKey: sharedRecipeKeys.weeklyTops() }, (prev) =>
    prev
      ? {
          ...prev,
          items: prev.items.map((item) =>
            item.id === id ? { ...item, title: patch.title, imageUrl } : item,
          ),
        }
      : prev,
  );
  queryClient.setQueriesData<InfiniteData<SharedRankingData>>(
    { queryKey: sharedRecipeKeys.rankings() },
    (prev) =>
      prev
        ? {
            ...prev,
            pages: prev.pages.map((page) => ({
              ...page,
              content: page.content.map((item) =>
                item.id === id ? { ...item, title: patch.title, imageUrl } : item,
              ),
            })),
          }
        : prev,
  );
}

/** 작성자 수정(PATCH multipart). image가 null이면 사진을 유지한다. */
function useUpdateSharedRecipeMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    networkMode: "always",
    gcTime: 0,
    mutationFn: updateSharedRecipe,
    onError: (error, { id }) => cacheSharedRecipeDenial(queryClient, id, error),
    onSuccess: async (result, { id }) => {
      await queryClient.cancelQueries({ queryKey: sharedRecipeKeys.detail(id), exact: true });
      queryClient.setQueryData<SharedRecipeAccess<SharedRecipeData>>(
        sharedRecipeKeys.detail(id),
        (prev) =>
          prev?.state === "visible"
            ? {
                ...prev,
                recipe: {
                  ...prev.recipe,
                  title: result.title,
                  imageUrl: result.imageUrl,
                },
              }
            : prev,
      );
      patchSharedRecipeLists(queryClient, id, result);
      void queryClient.invalidateQueries({ queryKey: sharedRecipeKeys.detail(id), exact: true });
      void queryClient.invalidateQueries({ queryKey: sharedRecipeKeys.lists() });
    },
  });
}

type EditValue = { title: string; image: File | null };

export type EditSharedRecipeFormOptions = {
  /** 수정할 공유 글의 레시피 본문. 없으면 불러오는 중. 마크업 확인용 값은 미리보기(app/dev)에서만 넘긴다 */
  recipe?: RecipeContent;
  /** 처음 사진 주소. 미리보기용 */
  initialPhotoUrl?: string;
  /** 처음 제목. 미리보기용(피그마 완료) */
  initialTitle?: string;
  /** 처음부터 제목 칸에 포커스. 미리보기용 */
  initialTitleFocused?: boolean;
  /**
   * "수정하기"를 눌렀을 때. 미리보기용. 실제 라우트는 PATCH API를 쓴다.
   * image는 새로 고른 사진을 공유 작성과 같이 전처리한 파일이고, 기존 사진을 그대로 두면 null이다.
   */
  onSubmit?: (value: EditValue) => void;
  /** 실제 라우트에서 불러온 공유 글 */
  loaded?: SharedRecipeDetail;
  isSubmitting?: boolean;
};

export type EditSharedRecipeContainerOptions = Omit<
  EditSharedRecipeFormOptions,
  "loaded" | "isSubmitting"
> & {
  sharedRecipeId?: number | null;
  live?: boolean;
};

/** 수정할 공유 글(상세 API)과 권한 확인·PATCH 요청·뒤로 가기 */
export function useEditSharedRecipeContainer({
  sharedRecipeId = null,
  live = false,
  onSubmit: previewSubmit,
}: EditSharedRecipeContainerOptions) {
  const router = useRouter();
  const query = useSharedRecipeQuery(sharedRecipeId, { enabled: live });
  const mutation = useUpdateSharedRecipeMutation();
  const requestLock = useRef(false);
  const hasError = live && (sharedRecipeId === null || query.isError);
  const forbidden = live && query.data !== undefined && query.data.canEdit !== true;
  const handleBack = () => {
    if (live && sharedRecipeId !== null) replaceBack(router, sharedRecipePath(sharedRecipeId));
    else router.back();
  };
  const handleSubmit = async (value: EditValue) => {
    if (!live) {
      previewSubmit?.(value);
      return;
    }
    if (sharedRecipeId === null || requestLock.current || mutation.isPending) return;
    requestLock.current = true;
    try {
      await mutation.mutateAsync({ id: sharedRecipeId, ...value });
      replaceBack(router, sharedRecipePath(sharedRecipeId));
    } catch (error) {
      trackErrorShown(error);
      throw error;
    } finally {
      requestLock.current = false;
    }
  };

  return {
    /** 잘못된 주소·불러오기 실패·수정 권한 없음 */
    loadError:
      hasError || forbidden
        ? {
            message:
              sharedRecipeId === null
                ? getErrorMessageByCode("SHARED_RECIPE_NOT_FOUND")
                : forbidden
                  ? "지금은 이 공유 글을 수정할 수 없어요"
                  : getSharedErrorMessage(query.error),
            retry:
              !forbidden && sharedRecipeId !== null && !query.isHidden
                ? () => void query.refetch()
                : null,
            isRetrying: query.isFetching,
          }
        : null,
    handleBack,
    loaded: query.data ? toSharedRecipeDetail(query.data) : undefined,
    handleSubmit,
    isSubmitting: live && mutation.isPending,
  };
}

/** 수정 폼: 사진 전처리(processSharedPhoto)·제목 검증·제출 잠금 */
export function useEditSharedRecipeForm({
  recipe: previewRecipe,
  initialPhotoUrl,
  initialTitle = "",
  initialTitleFocused = false,
  onSubmit,
  loaded,
  isSubmitting = false,
}: EditSharedRecipeFormOptions) {
  const recipe: RecipeContent | undefined = previewRecipe ?? loaded;
  const requestLock = useRef(false);
  const titleId = useId();
  const [picked, setPicked] = useState<{ url: string; file: File } | null>(null);
  const pickedUrl = useRef<string | null>(null);
  const mounted = useRef(false);
  const photoAttempt = useRef(0);
  const processing = useRef(false);
  const [isProcessingPhoto, setIsProcessingPhoto] = useState(false);
  const titleValue = previewRecipe ? initialTitle : (loaded?.title ?? initialTitle);
  const photoUrl = picked?.url ?? initialPhotoUrl ?? loaded?.imageUrl ?? undefined;
  const {
    register,
    control,
    handleSubmit,
    formState: { errors },
  } = useForm<{ title: string }>({
    resolver: zodResolver(titleSchema),
    defaultValues: { title: titleValue },
    values: { title: titleValue },
    resetOptions: { keepDirtyValues: true },
  });
  const title = useWatch({ control, name: "title" });
  const canSubmit = Boolean(
    recipe && photoUrl && title.trim() && !isProcessingPhoto && !isSubmitting,
  );
  const toast = useTimedToast<string>();
  const showError = (message: string) => toast.show(message);

  useEffect(() => {
    if (initialTitleFocused) document.getElementById(titleId)?.focus();
  }, [initialTitleFocused, titleId]);

  // 화면을 떠나면 처리 중인 사진의 결과는 버리고, 고른 사진의 임시 주소를 지운다
  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
      photoAttempt.current += 1;
      processing.current = false;
      setIsProcessingPhoto(false);
      if (pickedUrl.current) URL.revokeObjectURL(pickedUrl.current);
      pickedUrl.current = null;
    };
  }, []);

  const handlePhotoChange = async (file: File | undefined) => {
    if (!file || processing.current) return;
    processing.current = true;
    const attempt = ++photoAttempt.current;
    setIsProcessingPhoto(true);
    try {
      // 공유 작성과 같은 전처리. 원본 형식·용량이 아니라 처리한 결과(JPEG·PNG·WebP, 5MiB 이하)를 검사한다
      const processed = await processSharedPhoto(file);
      if (!mounted.current || attempt !== photoAttempt.current) return;
      const url = URL.createObjectURL(processed);
      if (pickedUrl.current) URL.revokeObjectURL(pickedUrl.current);
      pickedUrl.current = url;
      setPicked({ url, file: processed });
    } catch (error) {
      // 실패하면 지금 사진(원래 사진이나 앞서 고른 사진)을 그대로 둔다
      if (mounted.current && attempt === photoAttempt.current) {
        toast.show(
          error instanceof PhotoProcessingError
            ? error.message
            : "사진을 처리하지 못했어요. 다른 사진을 선택해 주세요",
        );
      }
    } finally {
      if (mounted.current && attempt === photoAttempt.current) {
        processing.current = false;
        setIsProcessingPhoto(false);
      }
    }
  };

  const handleEdit = async ({ title: nextTitle }: { title: string }) => {
    if (!canSubmit || processing.current || requestLock.current) return;
    requestLock.current = true;
    try {
      await onSubmit?.({ title: nextTitle.trim(), image: picked?.file ?? null });
    } catch (error) {
      showError(getSharedErrorMessage(error));
    } finally {
      requestLock.current = false;
    }
  };

  return {
    recipe,
    photoUrl,
    isProcessingPhoto,
    handlePhotoChange,
    titleId,
    register,
    titleError: errors.title?.message,
    canSubmit,
    submit: () => void handleSubmit(handleEdit)(),
    isSubmitting,
    toast,
  };
}
