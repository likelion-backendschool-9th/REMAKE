import { Suspense } from "react";
import type { Metadata } from "next";

import { isSocialProvider } from "../../_lib/recent-provider";
import { OAuthCallbackContainer } from "./_components/OAuthCallbackContainer/OAuthCallbackContainer";

export const metadata: Metadata = {
  title: "로그인",
  robots: { index: false },
};

type Search = string | string[] | undefined;

type Props = {
  params: Promise<{ provider: string }>;
  searchParams: Promise<{ code?: Search; state?: Search; error?: Search }>;
};

/**
 * 소셜 인증이 돌아오는 주소(/public/auth/callback/{kakao|naver|google}, 화면 없음, #95).
 * 제공자 콘솔에 이 주소를 등록한다. code로 로그인 API(API 1)를 부르고 온보딩·냉장고·원래 화면이나 로그인 화면으로 간다.
 * cacheComponents에서는 params·searchParams를 Suspense 안에서 읽는다.
 */
export default function OAuthCallbackPage(props: Props) {
  return (
    <Suspense fallback={<OAuthCallbackContainer />}>
      <Content {...props} />
    </Suspense>
  );
}

function first(value: Search): string | null {
  const raw = Array.isArray(value) ? value[0] : value;
  return raw ? raw : null;
}

async function Content({ params, searchParams }: Props) {
  const [{ provider }, search] = await Promise.all([params, searchParams]);
  return (
    <OAuthCallbackContainer
      provider={isSocialProvider(provider) ? provider : null}
      callback={{
        code: first(search.code),
        state: first(search.state),
        error: first(search.error),
      }}
      live
    />
  );
}
