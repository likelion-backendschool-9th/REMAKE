import type { Metadata } from "next";

import { NotFoundContainer } from "./_components/NotFoundContainer/NotFoundContainer";

// 앱 전체에 하나인 404(blueprint §12). 없는 주소와 notFound()를 부른 화면이 이 화면을 보인다
export const metadata: Metadata = {
  title: "페이지를 찾을 수 없어요",
};

export default function NotFound() {
  return <NotFoundContainer />;
}
