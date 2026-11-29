"use client";

import { useState } from "react";

import { zodResolver } from "@hookform/resolvers/zod";
import { useForm, useWatch } from "react-hook-form";
import { z } from "zod";

import { Button } from "@/components/Button/Button";
import { TextField } from "@/components/TextField/TextField";
import { api, isApiError, unwrap } from "@/lib/api/client";
import { getErrorMessage } from "@/lib/error-messages";
import { getQueryClient } from "@/lib/query-client";

import styles from "./TestAccountLoginForm.module.css";

const schema = z.object({
  loginId: z.string().trim().min(1).max(20),
  passcode: z.string().min(1).max(200),
});

type TestAccountForm = z.infer<typeof schema>;

/** 테스트 계정 로그인 실패 문구. 아이디·비밀번호 중 무엇이 틀렸는지는 서버가 알려 주지 않는다 */
function failureMessage(error: unknown): string {
  if (isApiError(error) && error.code === "OAUTH_FAILED") {
    return "아이디나 비밀번호를 확인해 주세요";
  }
  if (isApiError(error) && error.code === "NOT_FOUND") {
    return "지금은 테스트 계정으로 로그인할 수 없어요";
  }
  return getErrorMessage(error);
}

type TestAccountLoginFormProps = {
  /** 로그인에 성공하면 부른다. 넣은 아이디(앞뒤 공백 제거)를 넘긴다 */
  onLoggedIn: (loginId: string) => void;
};

/**
 * 1·2차 테스트용 계정 로그인(API T1). 아이디(tester01~tester24)와 따로 전달받은 공용 비밀번호를 넣는다.
 * 성공하면 소셜 로그인과 같은 쿠키가 심긴다. 테스트 계정은 서버에서 온보딩과 냉장고 재료를 채워 두므로 바로 과제를 시작한다.
 * 서버 설정이 꺼져 있으면 NOT_FOUND다.
 */
export function TestAccountLoginForm({ onLoggedIn }: TestAccountLoginFormProps) {
  const [failure, setFailure] = useState<string | null>(null);
  const {
    register,
    handleSubmit,
    control,
    formState: { isSubmitting },
  } = useForm<TestAccountForm>({
    resolver: zodResolver(schema),
    defaultValues: { loginId: "", passcode: "" },
  });
  const [loginId, passcode] = useWatch({ control, name: ["loginId", "passcode"] });
  const canSubmit = loginId.trim() !== "" && passcode !== "";

  const onSubmit = async (values: TestAccountForm) => {
    setFailure(null);
    try {
      unwrap(await api.POST("/api/v1/public/auth/test-account", { body: values }));
      // 이전 계정의 조회 결과가 남지 않게 비운다
      getQueryClient().clear();
      onLoggedIn(values.loginId);
    } catch (error) {
      setFailure(failureMessage(error));
    }
  };

  return (
    <form
      className={styles.form}
      onSubmit={handleSubmit(onSubmit)}
      noValidate
      aria-label="테스트 계정 로그인"
    >
      <TextField
        label="아이디"
        placeholder="tester01"
        autoComplete="username"
        autoCapitalize="none"
        spellCheck={false}
        {...register("loginId")}
      />
      <TextField
        label="비밀번호"
        type="password"
        autoComplete="current-password"
        errorMessage={failure ?? undefined}
        {...register("passcode")}
      />
      <Button type="submit" disabled={!canSubmit} isLoading={isSubmitting}>
        로그인
      </Button>
    </form>
  );
}
