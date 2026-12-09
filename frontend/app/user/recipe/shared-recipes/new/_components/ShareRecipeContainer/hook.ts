import { useEffect, useId, useRef, useState } from "react";
import { useRouter } from "next/navigation";

import { zodResolver } from "@hookform/resolvers/zod";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { useForm, useWatch } from "react-hook-form";
import { z } from "zod";

import { type RecipeDetailData, recipeKeys } from "@/api/recipes";
import { sharedRecipeKeys } from "@/api/shared-recipes";
import { useRecipeDetailQuery } from "@/hooks/recipes";
import { useTimedToast } from "@/hooks/useTimedToast";
import { getErrorMessageByCode } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import { replaceTab } from "@/lib/nav-transition";

import type { RecipeContent } from "../../../../_lib/recipe";
import { sharedRecipePath } from "../../../../_lib/recipe";
import { PhotoProcessingError, processSharedPhoto } from "../../../_lib/process-photo";
import { getSharedErrorMessage } from "../../../_lib/shared-feedback";
import { publishSharedRecipe } from "./api";

/** 제목 최대 길이: 다듬기 전 UTF-16 100자(Java @Size, HTML maxlength와 같음, domain-rules 7) */
export const TITLE_MAX_LENGTH = 100;
const titleSchema = z.object({
  title: z
    .string()
    .max(TITLE_MAX_LENGTH, "제목은 100자 이하로 입력해 주세요")
    .refine((value) => value.trim().length > 0, "제목을 입력해 주세요"),
});

/** 공유 작성. 성공하면 원본 상세의 shareable을 끄고(같은 주 재공유 막기) 공유 목록을 다시 받는다 */
function usePublishSharedRecipeMutation() {
  const queryClient = useQueryClient();
  return useMutation({
    networkMode: "always",
    gcTime: 0,
    mutationFn: publishSharedRecipe,
    onSuccess: (_data, { recipeId }) => {
      queryClient.setQueryData<RecipeDetailData>(recipeKeys.detail(recipeId), (prev) =>
        prev ? { ...prev, shareable: false } : prev,
      );
      void queryClient.invalidateQueries({ queryKey: recipeKeys.detail(recipeId) });
      void queryClient.invalidateQueries({ queryKey: sharedRecipeKeys.lists() });
    },
  });
}

export type ShareRecipeContainerOptions = {
  /** 공유할 내 레시피(API 30, 주소 ?recipeId=). 없으면 불러오는 중. 마크업 확인용 값은 미리보기(app/dev)에서만 넘긴다 */
  recipe?: RecipeContent;
  recipeId?: number | null;
  live?: boolean;
  /** 처음 사진 주소. 미리보기용(피그마 사진 수정·완료) */
  initialPhotoUrl?: string;
  /** 처음 제목. 미리보기용(피그마 완료) */
  initialTitle?: string;
  /** 처음부터 제목 칸에 포커스. 미리보기용(피그마 인풋 포커스) */
  initialTitleFocused?: boolean;
};

/** p4.1.1.1 레시피 공유 작성: 원본 상세(API 30)·사진 전처리·제목 검증·공유와 E54 shared_write_started */
export function useShareRecipeContainer({
  recipe: previewRecipe,
  recipeId = null,
  live = false,
  initialPhotoUrl,
  initialTitle = "",
  initialTitleFocused = false,
}: ShareRecipeContainerOptions) {
  const router = useRouter();
  const query = useRecipeDetailQuery(recipeId, { enabled: live });
  const mutation = usePublishSharedRecipeMutation();
  const requestLock = useRef(false);
  const mounted = useRef(false);
  const photoAttempt = useRef(0);
  const processing = useRef(false);
  const [isProcessingPhoto, setIsProcessingPhoto] = useState(false);
  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
      photoAttempt.current += 1;
      processing.current = false;
      setIsProcessingPhoto(false);
    };
  }, []);
  const hasError = live && (recipeId === null || query.isError);
  const recipe: RecipeContent | undefined =
    previewRecipe ??
    (!hasError && query.data
      ? {
          ...query.data,
          tips: query.data.tips ?? null,
          ingredients: query.data.ingredients.map((item) => ({
            ...item,
            amount: item.amount ?? null,
            // 생성·다시 받기 응답과 모양이 같아 타입상 null이 올 수 있다(상세 API 30은 항상 값이 있음)
            have: item.have ?? undefined,
          })),
        }
      : undefined);
  const canPublish = !live || query.data?.shareable === true;
  const titleId = useId();
  const [photoUrl, setPhotoUrl] = useState(initialPhotoUrl);
  const [image, setImage] = useState<File | null>(null);
  const {
    register,
    control,
    handleSubmit,
    formState: { errors },
  } = useForm<{ title: string }>({
    resolver: zodResolver(titleSchema),
    defaultValues: { title: initialTitle },
  });
  const title = useWatch({ control, name: "title" });
  const canShare = Boolean(
    recipe &&
    photoUrl &&
    title.trim() &&
    canPublish &&
    (!live || image) &&
    !mutation.isPending &&
    !isProcessingPhoto,
  );
  const toast = useTimedToast<string>();
  const started = useRef(false);
  useEffect(() => {
    if (!live || !query.data || started.current) return;
    started.current = true;
    track("shared_write_started", { recipe_id: query.data.id });
  }, [live, query.data]);
  useEffect(() => {
    if (live && query.error) trackErrorShown(query.error);
  }, [live, query.error]);
  const showError = (error: unknown) => {
    if (live) trackErrorShown(error);
    toast.show(getSharedErrorMessage(error));
  };

  useEffect(() => {
    if (initialTitleFocused) document.getElementById(titleId)?.focus();
  }, [initialTitleFocused, titleId]);

  // 고른 사진의 임시 주소는 바꾸거나 화면을 떠날 때 지운다(미리보기로 넘긴 주소는 blob이 아니라 그대로 둔다)
  useEffect(
    () => () => {
      if (photoUrl?.startsWith("blob:")) URL.revokeObjectURL(photoUrl);
    },
    [photoUrl],
  );

  const handlePhotoChange = async (file: File | undefined) => {
    if (!file || mutation.isPending || processing.current) return;
    processing.current = true;
    const attempt = ++photoAttempt.current;
    setIsProcessingPhoto(true);
    setImage(null);
    setPhotoUrl(undefined);
    try {
      const processed = await processSharedPhoto(file);
      if (!mounted.current || attempt !== photoAttempt.current) return;
      setImage(processed);
      setPhotoUrl(URL.createObjectURL(processed));
    } catch (error) {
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

  const handleShare = async ({ title }: { title: string }) => {
    if (
      !live ||
      !image ||
      recipeId === null ||
      !canShare ||
      processing.current ||
      requestLock.current
    )
      return;
    requestLock.current = true;
    try {
      const result = await mutation.mutateAsync({ recipeId, title, image });
      if (mounted.current) replaceTab(router, sharedRecipePath(result.id));
    } catch (error) {
      if (mounted.current) showError(error);
    } finally {
      requestLock.current = false;
    }
  };

  return {
    /** 잘못된 주소·원본 불러오기 실패 */
    loadError: hasError
      ? {
          message:
            recipeId === null
              ? getErrorMessageByCode("RECIPE_NOT_FOUND")
              : getSharedErrorMessage(query.error),
          retry: recipeId !== null ? () => void query.refetch() : null,
          isRetrying: query.isFetching,
        }
      : null,
    recipe,
    canPublish,
    photoUrl,
    isProcessingPhoto,
    handlePhotoChange,
    titleId,
    register,
    titleError: errors.title?.message,
    canShare,
    share: () => void handleSubmit(handleShare)(),
    isPending: mutation.isPending,
    toast,
  };
}
