"use client";

import { useEffect, useState } from "react";
import Image from "next/image";
import { useRouter } from "next/navigation";

import { BottomBar } from "@/components/BottomBar/BottomBar";
import { Button } from "@/components/Button/Button";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { pushForward, replaceBack } from "@/lib/nav-transition";

import { RECEIPT_SCAN_RESULT_PATH } from "../../../../_lib/paths";
import { useScanCapture } from "../../../_lib/capture";
import { getObjectUrl } from "../../_lib/object-url";
import { ReceiptViewer } from "../ReceiptViewer/ReceiptViewer";

import styles from "./ReceiptRegisterContainer.module.css";

const RECEIPTS_PATH = "/user/receipt/receipts";

/**
 * 영수증 등록하기(피그마 테스트 페이지 6201:5789·6229:5175, #467). 영수증 목록의 "첨부하기"로 고른 사진을 보여 준다.
 * 사진을 누르면 크게 보기가 열리고 X로 닫는다. "영수증 등록하기"를 누르면 같은 사진으로 스캔 결과 화면이 이어진다.
 * 사진은 Provider의 메모리에만 있어서, 새로고침으로 사라졌으면 영수증 목록으로 돌려보낸다.
 */
export function ReceiptRegisterContainer() {
  const router = useRouter();
  const { capture } = useScanCapture();
  const [isViewerOpen, setIsViewerOpen] = useState(false);
  const image = capture?.image ?? null;
  const photoUrl = image ? getObjectUrl(image) : null;

  useEffect(() => {
    if (!image) replaceBack(router, RECEIPTS_PATH);
  }, [image, router]);

  return (
    <>
      <SubHeader title="영수증 등록하기" onBack={() => replaceBack(router, RECEIPTS_PATH)} />
      <main className={styles.main}>
        {photoUrl && (
          <button
            type="button"
            className={styles.photo}
            onClick={() => setIsViewerOpen(true)}
            aria-label="영수증 사진 크게 보기"
          >
            <Image
              src={photoUrl}
              alt="고른 영수증 사진"
              fill
              sizes="(max-width: 480px) 100vw, 480px"
              unoptimized
              className={styles.image}
            />
          </button>
        )}
        <p className={styles.notice}>
          이번 테스트에서는 저희 측에서 영수증 이미지를 제공하고 있어요. 해당 이미지를 사용해서
          테스트를 진행해 주세요.
        </p>
      </main>
      <BottomBar>
        <Button disabled={!photoUrl} onClick={() => pushForward(router, RECEIPT_SCAN_RESULT_PATH)}>
          영수증 등록하기
        </Button>
      </BottomBar>
      {photoUrl && (
        <ReceiptViewer
          photoUrl={photoUrl}
          isOpen={isViewerOpen}
          onClose={() => setIsViewerOpen(false)}
        />
      )}
    </>
  );
}
