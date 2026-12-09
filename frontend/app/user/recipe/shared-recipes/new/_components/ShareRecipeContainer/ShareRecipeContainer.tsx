"use client";

import { useEffect, useId, useRef, useState } from "react";
import Image from "next/image";
import { useRouter } from "next/navigation";

import { zodResolver } from "@hookform/resolvers/zod";
import { AddIcon } from "@solar-icons/react/linear";
import { useForm, useWatch } from "react-hook-form";
import { z } from "zod";

import { BottomBar } from "@/components/BottomBar/BottomBar";
import { Button } from "@/components/Button/Button";
import { EmptyState } from "@/components/EmptyState/EmptyState";
import { SmallButton } from "@/components/SmallButton/SmallButton";
import { Spinner } from "@/components/Spinner/Spinner";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { TextField } from "@/components/TextField/TextField";
import { Toast } from "@/components/Toast/Toast";
import { useTimedToast } from "@/hooks/useTimedToast";
import { getErrorMessageByCode } from "@/lib/error-messages";
import { track, trackErrorShown } from "@/lib/events";
import { replaceTab } from "@/lib/nav-transition";
import { useRecipeDetailQuery } from "@/lib/queries/recipes";
import { usePublishSharedRecipeMutation } from "@/lib/queries/shared-recipes";

import { RecipeBody } from "../../../../_components/RecipeBody/RecipeBody";
import type { RecipeContent } from "../../../../_lib/recipe";
import { sharedRecipePath } from "../../../../_lib/recipe";
import { PhotoProcessingError, processSharedPhoto } from "../../../_lib/process-photo";
import { getSharedErrorMessage } from "../../../_lib/shared-feedback";

import styles from "./ShareRecipeContainer.module.css";

/** 제목 최대 길이: 다듬기 전 UTF-16 100자(Java @Size, HTML maxlength와 같음, domain-rules 7) */
const TITLE_MAX_LENGTH = 100;
const titleSchema = z.object({
  title: z
    .string()
    .max(TITLE_MAX_LENGTH, "제목은 100자 이하로 입력해 주세요")
    .refine((value) => value.trim().length > 0, "제목을 입력해 주세요"),
});

type ShareRecipeContainerProps = {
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

/**
 * p4.1.1.1 레시피 공유 작성. 사진 1장(필수, 누르면 고르기·바꾸기), 레시피 제목(필수, 100자), 레시피 내용(읽기 전용, 읽어 주기 없음),
 * "레시피 공유하기"(사진과 제목이 있어야 켜짐, 확인 모달 없음). 같은 레시피는 한 주에 한 번(domain-rules 7).
 * 상태: 기본 / 인풋 포커스 / 사진 수정(사진 고른 뒤) / 완료(사진·제목 다 있음).
 */
export function ShareRecipeContainer({
  recipe: previewRecipe,
  recipeId = null,
  live = false,
  initialPhotoUrl,
  initialTitle = "",
  initialTitleFocused = false,
}: ShareRecipeContainerProps) {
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
  const photoInputId = useId();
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

  return (
    <>
      <SubHeader title="레시피 공유하기" backHref="/user/recipe/saved-recipes" />
      <main
        className={styles.main}
        aria-busy={mutation.isPending || isProcessingPhoto || (!recipe && !hasError) || undefined}
      >
        {hasError ? (
          <EmptyState>
            <span role="alert">
              {recipeId === null
                ? getErrorMessageByCode("RECIPE_NOT_FOUND")
                : getSharedErrorMessage(query.error)}
            </span>
            <br />
            {recipeId !== null && (
              <SmallButton onClick={() => void query.refetch()} disabled={query.isFetching}>
                다시 시도
              </SmallButton>
            )}
          </EmptyState>
        ) : (
          <>
            {recipe && !canPublish && (
              <EmptyState>{getErrorMessageByCode("ALREADY_SHARED")}</EmptyState>
            )}

            {/* 사진 칸 전체가 파일 고르기. 사진이 있으면 "탭해서 이미지 수정" */}
            <input
              id={photoInputId}
              type="file"
              accept="image/jpeg,image/png,image/webp,image/heic,image/heif,.heic,.heif"
              disabled={mutation.isPending || isProcessingPhoto || !recipe || !canPublish}
              className={styles.srOnly}
              onChange={(event) => {
                void handlePhotoChange(event.target.files?.[0]);
                event.target.value = "";
              }}
            />
            <label
              htmlFor={photoInputId}
              className={styles.photo}
              data-empty={!photoUrl || undefined}
            >
              {isProcessingPhoto ? (
                <span className={styles.photoProcessing} role="status">
                  <Spinner label={null} />
                  사진을 처리하고 있어요
                </span>
              ) : photoUrl ? (
                <>
                  <Image
                    src={photoUrl}
                    alt="고른 레시피 사진"
                    fill
                    sizes="(max-width: 480px) 100vw, 480px"
                    unoptimized
                    className={styles.image}
                  />
                  <span className={styles.photoEdit}>탭해서 이미지 수정</span>
                </>
              ) : (
                <span className={styles.photoAdd}>
                  <Image
                    src="/images/recipe/photo-frame.svg"
                    alt=""
                    width={240}
                    height={48}
                    className={styles.photoFrame}
                  />
                  <AddIcon className={styles.photoAddIcon} aria-hidden="true" />
                  탭해서 이미지를 추가해 주세요
                </span>
              )}
            </label>

            <div className={styles.titleField}>
              <label htmlFor={titleId} className={styles.titleLabel}>
                레시피 제목
                <span className={styles.required} aria-hidden="true">
                  *
                </span>
                <span className={styles.srOnly}>(필수)</span>
              </label>
              <TextField
                id={titleId}
                placeholder="레시피 제목을 작성해 주세요"
                maxLength={TITLE_MAX_LENGTH}
                {...register("title")}
                disabled={mutation.isPending || isProcessingPhoto || !recipe || !canPublish}
                errorMessage={errors.title?.message}
                required
                clearLabel="레시피 제목 지우기"
              />
            </div>

            <RecipeBody recipe={recipe} />
          </>
        )}
      </main>

      <BottomBar className={styles.bottom}>
        <Button disabled={!canShare} onClick={() => void handleSubmit(handleShare)()}>
          레시피 공유하기
        </Button>
      </BottomBar>
      <div className={styles.toastArea} role="status" aria-live="polite">
        {toast.value && (
          <Toast variant="error" isLeaving={toast.isLeaving} onLeft={toast.remove}>
            {toast.value}
          </Toast>
        )}
      </div>
    </>
  );
}
