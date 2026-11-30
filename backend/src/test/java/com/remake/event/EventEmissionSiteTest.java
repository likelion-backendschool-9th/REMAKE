package com.remake.event;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import com.remake.event.domain.EventName;
import com.remake.event.domain.EventSource;

/**
 * SERVER 이벤트마다 main 코드에 {@code EventName.X} 참조(발행 지점)가 있는지 확인한다(#196).
 * 계약 이름만 맞고 실제 {@code EventTracker.track} 호출이 없으면 지표가 비는 일을 막기 위함이다.
 * CLIENT 발행은 프론트 화면 담당이며 이 테스트 범위가 아니다.
 */
class EventEmissionSiteTest {

	private static final Pattern EVENT_NAME_REF = Pattern.compile("EventName\\.([A-Z0-9_]+)");

	@Test
	void SERVER_이벤트는_main코드에_EventName참조가_있다() throws IOException {
		Set<String> referenced = referencedEventNameEnums(Path.of("src/main/java"));
		Set<String> missing = new HashSet<>();
		for (EventName name : EventName.values()) {
			if (name.getSource() != EventSource.SERVER) {
				continue;
			}
			if (!referenced.contains(name.name())) {
				missing.add(name.getWireName() + " (" + name.name() + ")");
			}
		}
		assertThat(missing)
				.as("SERVER EventName without any main-source reference (likely missing track call)")
				.isEmpty();
	}

	@Test
	void EventName_SERVER개수는_35개다() {
		long serverCount = Arrays.stream(EventName.values())
				.filter(name -> name.getSource() == EventSource.SERVER)
				.count();
		assertThat(serverCount).isEqualTo(35);
	}

	private static Set<String> referencedEventNameEnums(Path root) throws IOException {
		Set<String> found = new HashSet<>();
		try (Stream<Path> paths = Files.walk(root)) {
			for (Path path : paths.filter(p -> p.toString().endsWith(".java")).toList()) {
				if (path.endsWith("EventName.java")) {
					continue;
				}
				// 주석 속 EventName.X 예시(Javadoc 등)는 발행 지점이 아니므로 빼고 센다
				String text = stripJavaComments(Files.readString(path));
				Matcher matcher = EVENT_NAME_REF.matcher(text);
				while (matcher.find()) {
					found.add(matcher.group(1));
				}
			}
		}
		return found;
	}

	/** 블록 주석·줄 주석을 지운다. 문자열 리터럴 안의 // 는 거의 없고, 발행 참조 누락을 막는 목적이라 단순 치환으로 충분하다 */
	private static String stripJavaComments(String source) {
		return source.replaceAll("(?s)/\\*.*?\\*/", " ").replaceAll("//[^\\n]*", " ");
	}
}
