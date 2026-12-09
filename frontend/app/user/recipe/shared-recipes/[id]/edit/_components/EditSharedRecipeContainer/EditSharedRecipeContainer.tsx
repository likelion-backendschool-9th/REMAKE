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
import { Skeleton } from "@/components/Skeleton/Skeleton";
import { SmallButton } from "@/components/SmallButton/SmallButton";
import { Spinner } from "@/components/Spinner/Spinner";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { TextField } from "@/components/TextField/TextField";
import { Toast } from "@/components/Toast/Toast";
import { useTimedToast } from "@/hooks/useTimedToast";
import { getErrorMessageByCode } from "@/lib/error-messages";
import { trackErrorShown } from "@/lib/events";
import { replaceBack } from "@/lib/nav-transition";
import { useSharedRecipeQuery, useUpdateSharedRecipeMutation } from "@/lib/queries/shared-recipes";

import { RecipeBody } from "../../../../../_components/RecipeBody/RecipeBody";
import type { RecipeContent } from "../../../../../_lib/recipe";
import { sharedRecipePath } from "../../../../../_lib/recipe";
import { PhotoProcessingError, processSharedPhoto } from "../../../../_lib/process-photo";
import { getSharedErrorMessage } from "../../../../_lib/shared-feedback";
import { type SharedRecipeDetail, toSharedRecipeDetail } from "../../../_lib/shared-recipe-detail";

import styles from "./EditSharedRecipeContainer.module.css";

/** 제목 최대 길이: 공유 작성과 같음. 다듬기 전 UTF-16 100자 */
const TITLE_MAX_LENGTH = 100;
const titleSchema = z.object({
  title: z
    .string()
    .max(TITLE_MAX_LENGTH, "제목은 100자 이하로 입력해 주세요")
    .refine((value) => value.trim().length > 0, "제목을 입력해 주세요"),
});

type EditSharedRecipeContainerProps = {
  /** 수정할 공유 글의 레시피 본문. 없으면 불러오는 중. 마크업 확인용 값은 미리보기(app/dev)에서만 넘긴다 */
  recipe?: RecipeContent;
  sharedRecipeId?: number | null;
  live?: boolean;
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
  onSubmit?: (value: { title: string; image: File | null }) => void;
};

/**
 * p4.1.4.2.1 내 공유 레시피 수정. 헤더 "레시피 수정하기"(피그마 6078:5140, #328), 사진(탭해서 바꾸기), 레시피 제목(필수),
 * 레시피 내용(읽기 전용), 아래 "수정하기"(사진과 제목이 있어야 켜짐).
 * 수정 권한이 있는 작성자만 연다(canEdit). 제목·사진만 고치고 재료·단계는 그대로다.
 * 새 사진은 공유 작성과 같은 전처리(processSharedPhoto: HEIC 변환, 축소·압축 뒤 JPEG·PNG·WebP 5MiB 이하)를 거친다.
 */
export function EditSharedRecipeContainer(props: EditSharedRecipeContainerProps) {
  const { sharedRecipeId = null, live = false, onSubmit: previewSubmit } = props;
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
  if (hasError || forbidden) {
    return (
      <>
        <SubHeader title="레시피 수정하기" onBack={handleBack} />
        <main className={styles.main}>
          <EmptyState>
            <span role="alert">
              {sharedRecipeId === null
                ? getErrorMessageByCode("SHARED_RECIPE_NOT_FOUND")
                : forbidden
                  ? "지금은 이 공유 글을 수정할 수 없어요"
                  : getSharedErrorMessage(query.error)}
            </span>
            {!forbidden && sharedRecipeId !== null && !query.isHidden && (
              <SmallButton onClick={() => void query.refetch()} disabled={query.isFetching}>
                다시 시도
              </SmallButton>
            )}
          </EmptyState>
        </main>
      </>
    );
  }
  const handleSubmit = async (value: { title: string; image: File | null }) => {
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

  return (
    <EditSharedRecipeForm
      {...props}
      loaded={query.data ? toSharedRecipeDetail(query.data) : undefined}
      onSubmit={handleSubmit}
      onBack={handleBack}
      isSubmitting={live && mutation.isPending}
    />
  );
}

function EditSharedRecipeForm({
  recipe: previewRecipe,
  initialPhotoUrl,
  initialTitle = "",
  initialTitleFocused = false,
  onSubmit,
  onBack,
  loaded,
  isSubmitting = false,
}: EditSharedRecipeContainerProps & {
  loaded?: SharedRecipeDetail;
  isSubmitting?: boolean;
  onBack?: () => void;
}) {
  const recipe: RecipeContent | undefined = previewRecipe ?? loaded;
  const requestLock = useRef(false);
  const photoInputId = useId();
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

  return (
    <>
      <SubHeader title="레시피 수정하기" onBack={onBack} />
      <main
        className={styles.main}
        aria-busy={!recipe || isProcessingPhoto || isSubmitting || undefined}
      >
        <>
          <input
            id={photoInputId}
            type="file"
            accept="image/jpeg,image/png,image/webp,image/heic,image/heif,.heic,.heif"
            disabled={!recipe || isProcessingPhoto || isSubmitting}
            className={styles.srOnly}
            onChange={(event) => {
              void handlePhotoChange(event.target.files?.[0]);
              event.target.value = "";
            }}
          />
          {recipe ? (
            <label htmlFor={photoInputId} className={styles.photo}>
              {isProcessingPhoto ? (
                <span className={styles.photoProcessing} role="status">
                  <Spinner label={null} />
                  사진을 처리하고 있어요
                </span>
              ) : photoUrl ? (
                <>
                  <Image
                    src={photoUrl}
                    alt="공유 레시피 사진"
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
          ) : (
            <div className={styles.photo} data-loading>
              <Skeleton width="100%" height="100%" radius="0" />
            </div>
          )}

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
              disabled={!recipe}
              errorMessage={errors.title?.message}
              required
              clearLabel="레시피 제목 지우기"
            />
          </div>

          <RecipeBody recipe={recipe} />
        </>
      </main>

      <BottomBar className={styles.bottom}>
        <Button disabled={!canSubmit} onClick={() => void handleSubmit(handleEdit)()}>
          {isSubmitting ? "수정 중…" : "수정하기"}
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
