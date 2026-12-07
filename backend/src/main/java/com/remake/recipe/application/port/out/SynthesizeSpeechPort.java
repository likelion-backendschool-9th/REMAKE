package com.remake.recipe.application.port.out;

/**
 * 글을 음성(MP3)으로 바꾸는 외부 TTS. 넣는 글은 DB에 저장된 조리 단계뿐이고 사용자가 입력한 글은 넣지 않는다.
 * 실패하면 BusinessException(AI_UPSTREAM_ERROR 또는 AI_TIMEOUT)을 던진다.
 */
public interface SynthesizeSpeechPort {

	byte[] synthesize(String text);
}
