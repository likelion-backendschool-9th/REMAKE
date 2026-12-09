import { api, unwrap } from "@/api/client";

import type { EventLogItem, EventSource } from "../../_lib/event-log";

export type AdminEventsPage = { items: EventLogItem[]; page: number; hasNext: boolean };

/** 이벤트 로그 한 페이지(API 64). 한 번에 20건, 최근 순 */
export async function fetchAdminEventsPage({
  name,
  userId,
  source,
  excludeSeed,
  page,
}: {
  name: string;
  userId: number | undefined;
  source: EventSource | undefined;
  excludeSeed: boolean;
  page: number;
}): Promise<AdminEventsPage> {
  const data = unwrap(
    await api.GET("/api/v1/admin/events", {
      params: {
        query: {
          name: name.trim() || undefined,
          userId,
          source,
          excludeSeed,
          page,
          size: 20,
        },
      },
    }),
  );
  return { items: data.content.map(toEvent), page: data.page, hasNext: data.hasNext };
}

function toEvent(item: {
  id: number;
  occurredAt: string;
  eventName: string;
  userId: number | null;
  screen: string | null;
  source: string;
  sessionId: string | null;
  platform: string | null;
  appVersion: string | null;
  isSeed: boolean;
  properties: { [key: string]: unknown } | null;
}): EventLogItem {
  return {
    id: item.id,
    eventName: item.eventName,
    eventCode: "",
    eventDescription: item.eventName,
    userId: item.userId,
    sessionId: item.sessionId ?? "",
    source: item.source === "CLIENT" ? "CLIENT" : "SERVER",
    occurredAt: item.occurredAt,
    screen: item.screen ?? "",
    platform: item.platform ?? "",
    appVersion: item.appVersion ?? "",
    isSeed: item.isSeed,
    properties: propertiesOf(item.properties),
  };
}

function propertiesOf(properties: Record<string, unknown> | null): EventLogItem["properties"] {
  const result: EventLogItem["properties"] = {};
  for (const [key, value] of Object.entries(properties ?? {})) {
    if (typeof value === "string" || typeof value === "number" || typeof value === "boolean") {
      result[key] = value;
    } else if (value !== null && value !== undefined) {
      result[key] = JSON.stringify(value);
    }
  }
  return result;
}
