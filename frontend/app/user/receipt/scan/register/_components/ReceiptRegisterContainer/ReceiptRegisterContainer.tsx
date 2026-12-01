"use client";

import { useEffect, useRef, useState } from "react";
import { createPortal } from "react-dom";
import Image from "next/image";
import { useRouter } from "next/navigation";

import { CloseIcon } from "@solar-icons/react/linear";

import { BottomBar } from "@/components/BottomBar/BottomBar";
import { Button } from "@/components/Button/Button";
import { IconButton } from "@/components/IconButton/IconButton";
import { SubHeader } from "@/components/SubHeader/SubHeader";
import { useDialogLayer } from "@/hooks/useDialogLayer";
import { useIsClient } from "@/hooks/useIsClient";

import { RECEIPT_SCAN_RESULT_PATH } from "../../../../_lib/paths";
import { useScanCapture } from "../../../_lib/capture";
import { getObjectUrl } from "../../_lib/object-url";

import styles from "./ReceiptRegisterContainer.module.css";

const RECEIPTS_PATH = "/user/receipt/receipts";

/**
 * 영수증 등록하기(피그마 테스트 페이지 6201:5789·6229:5175, #467). 영수증 목록의 "첨부하기"로 고른 사진을 보여 준다.
 * 사진을 누르면 크게 보기가 열리고 X로 닫는다. "영수증 등록 하기"를 누르면 같은 사진으로 스캔 결과 화면이 이어진다.
 * 사진은 Provider의 메모리에만 있어서, 새로고침으로 사라졌으면 영수증 목록으로 돌려보낸다.
 */
export function ReceiptRegisterContainer() {
  const router = useRouter();
  const { capture } = useScanCapture();
  const [isViewerOpen, setIsViewerOpen] = useState(false);
  const image = capture?.image ?? null;
  const photoUrl = image ? getObjectUrl(image) : null;

  useEffect(() => {
    if (!image) router.replace(RECEIPTS_PATH);
  }, [image, router]);

  return (
    <>
      <SubHeader title="영수증 등록하기" onBack={() => router.replace(RECEIPTS_PATH)} />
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
          이번 테스트에서는 저희 측에서 영수증 이미지를 제공 하고 있습니다. 해당 이미지를 사용해서
          테스트를 진행해 주세요.
        </p>
      </main>
      <BottomBar>
        <Button disabled={!photoUrl} onClick={() => router.push(RECEIPT_SCAN_RESULT_PATH)}>
          영수증 등록 하기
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

type ReceiptViewerProps = { photoUrl: string; isOpen: boolean; onClose: () => void };

/** 영수증 크게 보기(피그마 6229:5175). 화면 높이에 맞춘 사진이 가로로 넘치면 좌우로 밀어 볼 수 있고, 처음에는 가운데를 보여 준다. */
function ReceiptViewer({ photoUrl, isOpen, onClose }: ReceiptViewerProps) {
  const layerRef = useRef<HTMLDivElement>(null);
  const scrollRef = useRef<HTMLDivElement>(null);
  const isClient = useIsClient();
  useDialogLayer(isOpen && isClient, onClose, layerRef);

  if (!isOpen || !isClient) return null;

  const centerPhoto = () => {
    const scroller = scrollRef.current;
    if (scroller) scroller.scrollLeft = (scroller.scrollWidth - scroller.clientWidth) / 2;
  };

  return createPortal(
    <div ref={layerRef} className={styles.layer}>
      <div
        role="dialog"
        aria-modal="true"
        aria-label="영수증 크게 보기"
        tabIndex={-1}
        className={styles.viewer}
      >
        <div ref={scrollRef} className={styles.scroller}>
          {/* 사진 크기가 사진마다 달라 Image의 고정 크기를 쓸 수 없다. 로컬 blob 주소라 최적화할 것도 없다 */}
          {/* eslint-disable-next-line @next/next/no-img-element */}
          <img
            src={photoUrl}
            alt="고른 영수증 사진"
            className={styles.large}
            onLoad={centerPhoto}
          />
        </div>
        <IconButton
          icon={<CloseIcon strokeWidth={1.5} />}
          label="닫기"
          onClick={onClose}
          className={styles.close}
        />
      </div>
    </div>,
    document.body,
  );
}
