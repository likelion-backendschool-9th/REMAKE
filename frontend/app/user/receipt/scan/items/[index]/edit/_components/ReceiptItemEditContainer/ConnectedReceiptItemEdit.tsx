"use client";

import { useParams } from "next/navigation";

import { useReceiptItemRoute } from "../../../../../_hooks/useReceiptItemRoute";
import { ReceiptItemEditContainer } from "./ReceiptItemEditContainer";

export function ConnectedReceiptItemEdit() {
  const { index: value } = useParams<{ index: string }>();
  const index = /^\d+$/.test(value) ? Number(value) : NaN;
  const result = useReceiptItemRoute(index);
  return <ReceiptItemEditContainer live item={result?.items[index]} index={index} />;
}
