"use client";

import { useEffect, useState } from "react";
import { useRouter } from "next/navigation";

import { zodResolver } from "@hookform/resolvers/zod";
import { StarIcon } from "@solar-icons/react/bold";
import { useForm, useWatch } from "react-hook-form";
import { z } from "zod";

import { BottomBar } from "@/components/BottomBar/BottomBar";
import { Button } from "@/components/Button/Button";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { isApiError } from "@/lib/api/client";
import { getErrorMessage } from "@/lib/error-messages";
import {
  useSatisfactionScoresQuery,
  useSaveSatisfactionScoresMutation,
} from "@/lib/queries/satisfaction-scores";
import { dismissTestRatingPrompt, TEST_PATH, TEST_RATING_PATH } from "@/lib/test-session";

import {
  SATISFACTION_GROUPS,
  SATISFACTION_QUESTION_COUNT,
  SATISFACTION_SCALE,
} from "../../../_lib/questions";
import { hasSentRating } from "../../../_lib/rating";

import styles from "./RatingContainer.module.css";

const QUESTION_CODES = SATISFACTION_GROUPS.flatMap((group) =>
  group.questions.map((question) => question.code),
);

/** 과제별 후기 글자 수 한도(2026-12-01 결정). 비워도 보낼 수 있다 */
export const REVIEW_MAX_LENGTH = 500;

const reviewKey = (groupId: string) => `review_${groupId}`;

// 별 값은 라디오라 문자열 "1"~"5"다. 12개를 모두 고르기 전에는 보내지 못한다(#441). 후기는 비워도 된다
const schema = z.object({
  ...Object.fromEntries(QUESTION_CODES.map((code) => [code, z.string().regex(/^[1-5]$/)])),
  ...Object.fromEntries(
    SATISFACTION_GROUPS.map((group) => [reviewKey(group.id), z.string().max(REVIEW_MAX_LENGTH)]),
  ),
});

type RatingFormValues = Record<string, string>;

const EMPTY_VALUES: RatingFormValues = {
  ...Object.fromEntries(QUESTION_CODES.map((code) => [code, ""])),
  ...Object.fromEntries(SATISFACTION_GROUPS.map((group) => [reviewKey(group.id), ""])),
};

type RatingContainerProps = {
  /** edit=별점을 고르고 보낸다(피그마 Frame 7537), view=내가 보낸 평가를 읽기만 한다(Frame 7538) */
  mode: "edit" | "view";
};

/**
 * 1·2차 테스트 별점 페이지(피그마 테스트 페이지 Frame 7537·7538). 테스트 인덱스에서 "테스트 완료"로 들어온다.
 * 과제별 질문 4개에 별 5개씩, 과제별 후기 입력칸(비워도 됨, 500자). 12개를 모두 고르면 "평가 전송 하기"가 켜진다.
 * 한 번 보낸 평가는 고칠 수 없고 view로 확인만 한다. 서버도 같은 회차에 다시 보내면 SATISFACTION_ALREADY_SUBMITTED(409)로 거절한다. 회차(1·2차)는 서버가 날짜로 정한다.
 */
export function RatingContainer({ mode }: RatingContainerProps) {
  const router = useRouter();
  const saved = useSatisfactionScoresQuery();
  const save = useSaveSatisfactionScoresMutation();
  const [failure, setFailure] = useState<string | null>(null);
  // 보내는 중에 저장 결과로 조회 캐시가 12개로 바뀌어도 "이미 보냈으면 읽기 화면으로" 이동이 완료 안내(done) 이동을 덮어쓰지 않게 표시해 둔다
  const [sending, setSending] = useState(false);
  const isView = mode === "view";

  // 별점 페이지에 들어왔으면 "평가 하기" 토스트는 할 일을 다 했다
  useEffect(() => {
    if (!isView) dismissTestRatingPrompt();
  }, [isView]);

  const { register, handleSubmit, control, reset } = useForm<RatingFormValues>({
    resolver: zodResolver(schema),
    defaultValues: EMPTY_VALUES,
  });
  const values = useWatch({ control });
  const selectedCount = QUESTION_CODES.filter((code) => values[code]).length;
  const allSelected = selectedCount === SATISFACTION_QUESTION_COUNT;

  const savedScores = saved.data?.scores;
  const savedReviews = saved.data?.reviews;
  const hasSaved = hasSentRating(saved.data);

  // 저장한 점수가 있으면 그 값으로 채운다. 이번 회차에 이미 보냈다면(점수나 후기가 하나라도 있으면) 입력 화면 대신 평가를 마친 안내(Frame 7539, #472)로 보낸다
  useEffect(() => {
    if (!savedScores) return;
    reset({
      ...EMPTY_VALUES,
      ...Object.fromEntries(savedScores.map((score) => [score.questionCode, String(score.score)])),
      ...Object.fromEntries(
        (savedReviews ?? []).map((review) => [reviewKey(review.taskKey), review.content]),
      ),
    });
    if (!isView && hasSaved && !sending) router.replace(`${TEST_RATING_PATH}/finished`);
  }, [savedScores, savedReviews, hasSaved, isView, sending, reset, router]);

  const onSubmit = async (formValues: RatingFormValues) => {
    setFailure(null);
    setSending(true);
    try {
      await save.mutateAsync({
        answers: QUESTION_CODES.map((code) => ({
          questionCode: code,
          score: Number(formValues[code]),
        })),
        // 후기는 비워도 된다. 비어 있으면 서버가 그 과제의 후기를 두지 않는다
        reviews: SATISFACTION_GROUPS.map((group) => ({
          taskKey: group.id,
          content: formValues[reviewKey(group.id)] ?? "",
        })),
      });
      router.replace("/test/rating/done");
    } catch (error) {
      // 이미 보낸 회차다(다른 탭·기기에서 먼저 보냈거나, 저장한 점수를 불러오지 못해 입력 화면이 열린 경우). 평가를 마친 안내로 보낸다
      if (isApiError(error) && error.code === "SATISFACTION_ALREADY_SUBMITTED") {
        // 안내 화면이 같은 조회 캐시를 보므로, 서버에 저장된 값으로 먼저 바꿔 둔다
        await saved.refetch();
        router.replace(`${TEST_RATING_PATH}/finished`);
        return;
      }
      setSending(false);
      setFailure(getErrorMessage(error));
    }
  };

  return (
    <div className={styles.page}>
      <SubHeader title="과제 리스트로 돌아가기" onBack={() => router.push(TEST_PATH)} />

      <form
        onSubmit={handleSubmit(onSubmit)}
        noValidate
        aria-label={isView ? "내가 준 평가" : "평가 남기기"}
        className={styles.form}
      >
        <header className={styles.intro}>
          <p className={styles.lead}>
            {isView ? (
              "내가 준 평가예요"
            ) : (
              <>
                서비스를 시연해 보시고
                <br />
                테스터 분들의 후기를 남겨주세요
              </>
            )}
          </p>
          {!isView && (
            <p className={styles.requiredNote}>
              <span className={styles.required} aria-hidden="true">
                *
              </span>{" "}
              필수 응답
            </p>
          )}
          {!isView && (
            <ul className={styles.scale} aria-label="점수 뜻">
              {SATISFACTION_SCALE.map((item) => (
                <li key={item.score} className={styles.scaleItem}>
                  <span className={styles.scaleScore}>{item.score}</span>
                  {item.label}
                </li>
              ))}
            </ul>
          )}
        </header>

        {SATISFACTION_GROUPS.map((group, groupIndex) => (
          <section
            key={group.id}
            className={styles.group}
            data-first={groupIndex === 0 || undefined}
            aria-labelledby={`rating-group-${group.id}`}
          >
            <div className={styles.groupHead}>
              <h2 id={`rating-group-${group.id}`} className={styles.groupTitle}>
                {group.title}
              </h2>
              {!isView && (
                <span className={styles.groupCount}>
                  {group.questions.filter((question) => values[question.code]).length}/
                  {group.questions.length}
                </span>
              )}
            </div>

            <div className={styles.questions}>
              {group.questions.map((question, questionIndex) => {
                const selected = Number(values[question.code] || 0);
                const selectedLabel = SATISFACTION_SCALE.find(
                  (item) => item.score === selected,
                )?.label;
                return (
                  <div
                    key={question.code}
                    className={styles.question}
                    role="radiogroup"
                    aria-label={question.text}
                    aria-required={!isView || undefined}
                  >
                    <p className={styles.questionText}>
                      <span className={styles.questionNumber}>{questionIndex + 1}.</span>{" "}
                      {question.text}
                      {!isView && (
                        <span className={styles.required} aria-hidden="true">
                          {" "}
                          *
                        </span>
                      )}
                    </p>
                    {question.hint && !isView && <p className={styles.hint}>{question.hint}</p>}
                    {/* 고른 점수의 뜻은 문항과 별 사이에 둔다. 고르기 전에도 줄 높이를 잡아 화면이 밀리지 않게 한다 */}
                    <p className={styles.picked} aria-hidden="true">
                      {selectedLabel}
                    </p>
                    <div className={styles.stars}>
                      {SATISFACTION_SCALE.map((item) => (
                        <label
                          key={item.score}
                          className={styles.star}
                          data-filled={item.score <= selected || undefined}
                          data-readonly={isView || undefined}
                        >
                          <input
                            type="radio"
                            value={String(item.score)}
                            className={styles.radio}
                            aria-label={`${item.score}점 ${item.label}`}
                            disabled={isView}
                            {...register(question.code)}
                          />
                          <StarIcon className={styles.starIcon} aria-hidden="true" />
                        </label>
                      ))}
                    </div>
                  </div>
                );
              })}

              {/* 후기는 비워도 된다(500자) */}
              {(!isView || values[reviewKey(group.id)]) && (
                <h3 id={`rating-review-${group.id}`} className={styles.reviewTitle}>
                  후기
                </h3>
              )}
              {!isView && (
                <textarea
                  className={styles.review}
                  placeholder="해당 기능에 대한 솔직한 리뷰를 남겨주세요"
                  maxLength={REVIEW_MAX_LENGTH}
                  aria-labelledby={`rating-group-${group.id} rating-review-${group.id}`}
                  {...register(reviewKey(group.id))}
                />
              )}
              {isView && values[reviewKey(group.id)] && (
                <p className={styles.reviewText}>{values[reviewKey(group.id)]}</p>
              )}
              {!isView && (
                <p className={styles.reviewNotice}>이름·연락처 같은 개인정보는 쓰지 말아 주세요</p>
              )}
            </div>
          </section>
        ))}

        {failure && (
          <p className={styles.error} role="alert">
            {failure}
          </p>
        )}

        {!isView && (
          <BottomBar
            topNotice={
              allSelected
                ? "모두 골랐어요. 후기는 비워 둬도 돼요"
                : `${selectedCount}/${SATISFACTION_QUESTION_COUNT}개 골랐어요`
            }
          >
            <Button type="submit" disabled={!allSelected} isLoading={save.isPending}>
              평가 전송 하기
            </Button>
          </BottomBar>
        )}
      </form>
    </div>
  );
}
