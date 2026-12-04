package com.remake.user.adapter.out.mail;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import com.remake.global.config.RemakeMailProperties;
import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;

class SmtpDeletionCodeMailAdapterTest {

	@Test
	void 인증번호_메일을_보내고_본문에_번호를_넣는다() {
		JavaMailSender mailSender = mock(JavaMailSender.class);
		RemakeMailProperties props = new RemakeMailProperties("smtp.example.com", 587, "user", "pass",
				"noreply@example.com", true);
		SmtpDeletionCodeMailAdapter adapter = new SmtpDeletionCodeMailAdapter(mailSender, props);

		adapter.send("member@example.com", "123456");

		ArgumentCaptor<SimpleMailMessage> captor = ArgumentCaptor.forClass(SimpleMailMessage.class);
		verify(mailSender).send(captor.capture());
		SimpleMailMessage message = captor.getValue();
		org.assertj.core.api.Assertions.assertThat(message.getFrom()).isEqualTo("noreply@example.com");
		org.assertj.core.api.Assertions.assertThat(message.getTo()).containsExactly("member@example.com");
		org.assertj.core.api.Assertions.assertThat(message.getSubject()).isEqualTo("[리메이크] 계정 삭제 인증번호");
		org.assertj.core.api.Assertions.assertThat(message.getText()).contains("123456");
	}

	@Test
	void from이_비면_SERVICE_UNAVAILABLE이다() {
		JavaMailSender mailSender = mock(JavaMailSender.class);
		RemakeMailProperties props = new RemakeMailProperties("smtp.example.com", 587, "", "", "", true);
		SmtpDeletionCodeMailAdapter adapter = new SmtpDeletionCodeMailAdapter(mailSender, props);

		assertThatThrownBy(() -> adapter.send("member@example.com", "123456"))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.SERVICE_UNAVAILABLE);
	}

	@Test
	void SMTP_실패는_SERVICE_UNAVAILABLE이다() {
		JavaMailSender mailSender = mock(JavaMailSender.class);
		doThrow(new MailSendException("down")).when(mailSender).send(any(SimpleMailMessage.class));
		RemakeMailProperties props = new RemakeMailProperties("smtp.example.com", 587, "user", "pass",
				"noreply@example.com", true);
		SmtpDeletionCodeMailAdapter adapter = new SmtpDeletionCodeMailAdapter(mailSender, props);

		assertThatThrownBy(() -> adapter.send("member@example.com", "123456"))
				.isInstanceOf(BusinessException.class)
				.extracting(ex -> ((BusinessException) ex).getErrorCode())
				.isEqualTo(ErrorCode.SERVICE_UNAVAILABLE);
	}
}
