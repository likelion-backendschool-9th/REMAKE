package com.remake.ingredient;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.remake.global.web.LoginUserIdArgumentResolver;
import com.remake.support.IntegrationTestSupport;

// API 14: 이름(필수)과 카테고리(선택)로 단위를 정해 준다. 카테고리가 있으면 저장할 때와 같은 단위이고,
// 없으면 사전 이름과 정확히 같을 때만 사전 단위이고 아니면 EA이다.
class IngredientUnitApiTest extends IntegrationTestSupport {

	private static final String URL = "/api/v1/user/ingredient-units";

	private MockHttpServletRequestBuilder login(MockHttpServletRequestBuilder request) {
		return request.requestAttr(LoginUserIdArgumentResolver.ATTRIBUTE, createUser());
	}

	@Test
	void 로그인_정보가_없으면_401이다() throws Exception {
		mockMvc.perform(get(URL).param("name", "대파")).andExpect(status().isUnauthorized());
	}

	@Test
	void 이름에_NUL_문자가_있으면_INVALID_INPUT이다() throws Exception {
		// NUL 문자는 PostgreSQL이 문자열로 저장하지 못해 검사하지 않으면 500이 된다
		mockMvc.perform(login(get(URL).param("name", "양" + (char) 0 + "파")))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"))
				.andExpect(jsonPath("$.fieldErrors[?(@.field == 'name')]").exists());
	}

	@Test
	void 사전_이름과_같으면_사전_단위를_준다() throws Exception {
		mockMvc.perform(login(get(URL).param("name", "대파")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.unit").value("BUNCH"))
				.andExpect(jsonPath("$.unitSource").value("CATALOG"));
		mockMvc.perform(login(get(URL).param("name", " 우유 ")))
				.andExpect(jsonPath("$.unit").value("ML"))
				.andExpect(jsonPath("$.unitSource").value("CATALOG"));
	}

	@Test
	void 사전_이름과_정확히_같을_때만_재료_이미지를_준다() throws Exception {
		// 등록(#542)과 같이 앞뒤 공백만 빼고 정확히 같아야 한다. 아니면 null이라 화면이 카테고리 이미지를 쓴다
		mockMvc.perform(login(get(URL).param("name", " 대파 ")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.imageUrl").value("/images/ingredients/green_onion.webp"));
		mockMvc.perform(login(get(URL).param("name", "유기농 우유").param("categoryCode", "DAIRY_EGG")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.imageUrl").doesNotExist());
		mockMvc.perform(login(get(URL).param("name", "없는재료이름")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.imageUrl").doesNotExist());
	}

	@Test
	void 사전에_없는_이름은_EA다() throws Exception {
		mockMvc.perform(login(get(URL).param("name", "없는재료이름")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.unit").value("EA"))
				.andExpect(jsonPath("$.unitSource").value("DEFAULT"));
	}

	@Test
	void 사전에서_원래_EA인_재료는_CATALOG다() throws Exception {
		// 계란처럼 사전 단위가 EA인 재료는 기본값과 단위가 같아도 사용자가 고칠 수 없다(#642)
		mockMvc.perform(login(get(URL).param("name", "계란").param("categoryCode", "DAIRY_EGG")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.unit").value("EA"))
				.andExpect(jsonPath("$.unitSource").value("CATALOG"));
	}

	@Test
	void 카테고리가_없으면_수식어가_붙은_이름은_EA다() throws Exception {
		mockMvc.perform(login(get(URL).param("name", "유기농 우유")))
				.andExpect(jsonPath("$.unit").value("EA"));
	}

	@Test
	void 카테고리를_넣으면_저장할_때와_같은_단위를_준다() throws Exception {
		// 같은 카테고리의 사전 이름이 들어 있으면 그 단위다
		mockMvc.perform(login(get(URL).param("name", "유기농 우유").param("categoryCode", "DAIRY_EGG")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.unit").value("ML"))
				.andExpect(jsonPath("$.unitSource").value("CATALOG"));
		// 카테고리가 다르면 들어 있어도 쓰지 않는다
		mockMvc.perform(login(get(URL).param("name", "유기농 우유").param("categoryCode", "VEGETABLE")))
				.andExpect(jsonPath("$.unit").value("EA"))
				.andExpect(jsonPath("$.unitSource").value("DEFAULT"));
		// 사전 이름과 정확히 같으면 카테고리와 상관없이 사전 단위다
		mockMvc.perform(login(get(URL).param("name", "대파").param("categoryCode", "MEAT")))
				.andExpect(jsonPath("$.unit").value("BUNCH"))
				.andExpect(jsonPath("$.unitSource").value("CATALOG"));
	}

	@Test
	void 없는_카테고리_코드는_INVALID_INPUT이다() throws Exception {
		mockMvc.perform(login(get(URL).param("name", "우유").param("categoryCode", "NOPE")))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
	}

	@Test
	void 이름이_없거나_비어_있으면_INVALID_INPUT이다() throws Exception {
		mockMvc.perform(login(get(URL)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		mockMvc.perform(login(get(URL).param("name", "   ")))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
	}
}
