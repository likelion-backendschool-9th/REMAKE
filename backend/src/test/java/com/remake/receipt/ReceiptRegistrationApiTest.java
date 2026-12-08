package com.remake.receipt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;

import com.jayway.jsonpath.JsonPath;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.request.MockMultipartHttpServletRequestBuilder;

import com.remake.auth.application.port.out.JwtTokenPort;
import com.remake.auth.domain.SocialProfile;
import com.remake.cart.application.port.in.AutomaticCartDeductionCommand;
import com.remake.global.config.UploadProperties;
import com.remake.global.error.BusinessException;
import com.remake.global.error.ErrorCode;
import com.remake.ingredient.domain.IngredientCategoryCode;
import com.remake.ingredient.domain.IngredientUnit;
import com.remake.ingredient.domain.StorageLocation;
import com.remake.receipt.application.port.in.RegisterReceiptUseCase;
import com.remake.support.IntegrationTestSupport;
import com.remake.user.domain.AuthProvider;
import com.remake.user.domain.UserRole;

import jakarta.servlet.http.Cookie;

class ReceiptRegistrationApiTest extends IntegrationTestSupport {

	@Autowired
	private UploadProperties uploadProperties;

	private Path imageDirectory() {
		return Path.of(uploadProperties.rootDirectory(), "receipts");
	}

	@Autowired
	RegisterReceiptUseCase registerReceiptUseCase;

	@Autowired
	private JwtTokenPort jwtTokens;

	private Long userId;

	@BeforeEach
	void createReceiptOwner() throws Exception {
		Files.createDirectories(imageDirectory());
		userId = createUser();
	}

	@Test
	void 소셜_로그인에서_발급한_쿠키로_본인_영수증을_저장한다() throws Exception {
		String redirectUri = "http://localhost:3000/callback";
		when(socialOAuthAdapter.exchange(AuthProvider.KAKAO, "receipt-code", redirectUri, null))
				.thenReturn(new SocialProfile(AuthProvider.KAKAO, "receipt-login", null));
		Cookie accessToken = mockMvc.perform(post("/api/v1/public/auth/oauth/kakao")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"code":"receipt-code","redirectUri":"http://localhost:3000/callback"}
						""")).andExpect(status().isOk()).andReturn().getResponse().getCookie("ACCESS_TOKEN");
		assertThat(accessToken).isNotNull();
		Long loginUserId = jdbcTemplate.queryForObject(
				"SELECT id FROM users WHERE provider_user_id = 'receipt-login'", Long.class);

		mockMvc.perform(receiptRequest("양파", "우유").cookie(accessToken)).andExpect(status().isCreated());
		assertThat(jdbcTemplate.queryForList("SELECT user_id FROM receipts", Long.class))
				.containsExactly(loginUserId);
	}

	@Test
	void 영수증_품목을_모두_저장하고_냉장고에_등록한다() throws Exception {
		mockMvc.perform(request("양파", "우유")).andExpect(status().isCreated())
				.andExpect(jsonPath("$.receiptId").isNumber()).andExpect(jsonPath("$.ingredientCount").value(2));

		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM receipt_items", Long.class)).isEqualTo(2);
		assertThat(jdbcTemplate.queryForObject("SELECT store_code FROM receipts", String.class)).isNull();
		assertThat(jdbcTemplate.queryForObject("SELECT receipt_number FROM receipts", String.class))
				.isEqualTo("000123");
		assertThat(jdbcTemplate.queryForObject("SELECT purchased_time::text FROM receipts", String.class))
				.isEqualTo("14:25:00");
		assertThat(jdbcTemplate.queryForList("""
				SELECT ri.name FROM ingredients i JOIN receipt_items ri ON ri.id = i.receipt_item_id
				""", String.class)).containsExactlyInAnyOrder("양파", "우유");
		String imageKey = jdbcTemplate.queryForObject("SELECT image_key FROM receipts", String.class);
		assertThat(Files.readAllBytes(imageDirectory().resolve(imageKey))).containsExactly(1, 2, 3);

		awaitEventWrites();
		assertThat(jdbcTemplate.queryForList("SELECT event_name FROM events", String.class))
				.containsExactlyInAnyOrder("receipt_saved", "ingredient_added", "ingredient_added");
		assertThat(jdbcTemplate.queryForObject("""
				SELECT (properties->>'food_total_amount')::bigint FROM events WHERE event_name = 'receipt_saved'
				""", Long.class)).isEqualTo(4500L);
		assertThat(jdbcTemplate.queryForObject("""
				SELECT (properties->>'registered_count')::int FROM events WHERE event_name = 'receipt_saved'
				""", Integer.class)).isEqualTo(2);
		assertThat(jdbcTemplate.queryForList("""
				SELECT jsonb_object_keys(properties) FROM events WHERE event_name = 'receipt_saved'
				""", String.class)).containsExactlyInAnyOrder("receipt_id", "registered_count", "food_total_amount",
				"cart_removed_count");
	}

	@Test
	void OCR_통계가_있으면_성공_이벤트에_정수로_기록한다() throws Exception {
		mockMvc.perform(receiptWithItems(onionItem(1) + "," + onionItem(2), """
				"ocrStats":{"ocrItemCount":2,"editedItemCount":1,"deletedItemCount":1,"addedItemCount":1,"durationSec":35},
				""")).andExpect(status().isCreated());

		awaitEventWrites();
		assertThat(jdbcTemplate.queryForList("""
				SELECT key || ':' || jsonb_typeof(value) || ':' || value::text
				  FROM events CROSS JOIN LATERAL jsonb_each(properties)
				 WHERE event_name = 'receipt_saved'
				""", String.class)).contains("ocr_item_count:number:2", "edited_item_count:number:1",
				"deleted_item_count:number:1", "added_item_count:number:1", "duration_sec:number:35");
	}

	@Test
	void 통계의_실제_0은_생략하지_않는다() throws Exception {
		mockMvc.perform(receiptWithItems(onionItem(1), """
				"ocrStats":{"ocrItemCount":1,"editedItemCount":0,"deletedItemCount":0,"addedItemCount":0,"durationSec":0},
				""")).andExpect(status().isCreated());

		awaitEventWrites();
		assertThat(jdbcTemplate.queryForObject("""
				SELECT (properties->>'duration_sec')::int FROM events WHERE event_name = 'receipt_saved'
				""", Integer.class)).isZero();
		assertThat(jdbcTemplate.queryForObject("""
				SELECT (properties->>'edited_item_count')::int FROM events WHERE event_name = 'receipt_saved'
				""", Integer.class)).isZero();
	}

	@ParameterizedTest
	@ValueSource(strings = {
		"""
		{"ocrItemCount":1,"editedItemCount":0,"deletedItemCount":0,"addedItemCount":0,"durationSec":-1}
		""",
		"""
		{"ocrItemCount":1,"editedItemCount":0,"deletedItemCount":0,"addedItemCount":0,"durationSec":0.5}
		""",
		"""
		{"ocrItemCount":1,"editedItemCount":0.0,"deletedItemCount":0,"addedItemCount":0,"durationSec":0}
		""",
		"""
		{"ocrItemCount":1,"editedItemCount":0,"deletedItemCount":0,"addedItemCount":0,"durationSec":"35"}
		""",
		"""
		{"ocrItemCount":1,"editedItemCount":0,"deletedItemCount":0,"addedItemCount":0}
		""",
		"""
		{"ocrItemCount":1,"editedItemCount":1,"deletedItemCount":1,"addedItemCount":1,"durationSec":0}
		""",
		"""
		{"ocrItemCount":1,"editedItemCount":0,"deletedItemCount":0,"addedItemCount":1,"durationSec":0}
		"""
	})
	void 잘못된_OCR_통계는_저장과_이벤트_발행_전에_거절한다(String stats) throws Exception {
		mockMvc.perform(receiptWithItems(onionItem(1), "\"ocrStats\":" + stats + ","))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));

		awaitEventWrites();
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM receipts", Long.class)).isZero();
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM events", Long.class)).isZero();
		try (var files = Files.list(imageDirectory())) {
			assertThat(files).isEmpty();
		}
	}

	@Test
	void 팩당_중량을_환산하고_사전_단위가_팩이면_구매_수량을_저장한다() throws Exception {
		mockMvc.perform(receiptWithItems("""
				{"name":"한돈 돼지고기","categoryCode":"MEAT","purchaseQuantity":2,"storage":"FRIDGE",
				 "volume":{"amount":0.5,"unit":"KG","scope":"PER_PACK"}},
				{"name":"과자","categoryCode":"ETC","purchaseQuantity":2,"packageUnit":"PACK","storage":"PANTRY"}
				""")).andExpect(status().isCreated()).andExpect(jsonPath("$.cartRemovedCount").value(0));
		for (String table : List.of("receipt_items", "ingredients")) {
			assertThat(jdbcTemplate.queryForList(
					"SELECT name || ':' || trim_scale(amount) || ':' || unit FROM " + table, String.class))
					.containsExactlyInAnyOrder("한돈 돼지고기:1000:G", "과자:2:PACK");
		}
	}

	@Test
	void 전체_중량은_사전_단위로_환산하고_구매_수량을_다시_곱하지_않는다() throws Exception {
		mockMvc.perform(receiptWithItems("""
				{"name":"한돈 돼지고기","categoryCode":"MEAT","purchaseQuantity":3,"storage":"FRIDGE",
				 "volume":{"amount":0.6,"unit":"KG","scope":"TOTAL"}}
				""")).andExpect(status().isCreated());

		for (String table : List.of("receipt_items", "ingredients")) {
			assertThat(jdbcTemplate.queryForObject("SELECT trim_scale(amount) || ':' || unit FROM " + table,
					String.class)).isEqualTo("600:G");
		}
	}

	@Test
	void 기본값_재료는_확인한_단위로_등록하고_장바구니를_차감한다() throws Exception {
		Long cartId = cartItem(userId, "SEASONING", "트러플오일", "ML", "100");
		mockMvc.perform(receiptWithItems("""
				{"name":"트러플오일","categoryCode":"SEASONING","purchaseQuantity":1,
				 "amount":250,"confirmedUnit":"ML","storage":"PANTRY"}
				""")).andExpect(status().isCreated()).andExpect(jsonPath("$.cartRemovedCount").value(1));

		for (String table : List.of("receipt_items", "ingredients")) {
			assertThat(jdbcTemplate.queryForObject("SELECT trim_scale(amount) || ':' || unit FROM " + table,
					String.class)).isEqualTo("250:ML");
		}
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM cart_items WHERE id = ?", Long.class, cartId))
				.isZero();
		Long ingredientId = jdbcTemplate.queryForObject("SELECT id FROM ingredients", Long.class);
		mockMvc.perform(patch("/api/v1/user/ingredients/{id}", ingredientId).cookie(accessToken(userId))
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name":"대파","categoryCode":"VEGETABLE","confirmedUnit":"ML"}
						"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.unit").value("ML"))
				.andExpect(jsonPath("$.amount").value(250))
				.andExpect(jsonPath("$.unitFollowsName").value(false));
	}

	@Test
	void 기본값_재료는_선택한_단위의_총량을_용량에서_계산할_수_있다() throws Exception {
		mockMvc.perform(receiptWithItems("""
				{"name":"트러플오일","categoryCode":"SEASONING","purchaseQuantity":2,"packageUnit":"PACK",
				 "confirmedUnit":"ML","storage":"PANTRY","volume":{"amount":0.25,"unit":"L","scope":"PER_PACK"}}
				""")).andExpect(status().isCreated());
		assertThat(jdbcTemplate.queryForObject("SELECT trim_scale(amount) || ':' || unit FROM receipt_items",
				String.class)).isEqualTo("500:ML");
	}

	@ParameterizedTest
	@ValueSource(strings = {"ML", "PACK", "BUNCH"})
	void 기본값_단위를_바꿀_때_구매_개수를_새_단위로_그대로_저장하지_않는다(String unit) throws Exception {
		mockMvc.perform(receiptWithItems("""
				{"name":"트러플오일","categoryCode":"SEASONING","purchaseQuantity":1,
				 "confirmedUnit":"%s","storage":"PANTRY"}
				""".formatted(unit))).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"))
				.andExpect(jsonPath("$.fieldErrors[0].field").value("items[0].amount"));
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM receipts", Long.class)).isZero();
	}

	@Test
	void 사전에서_원래_개인_재료는_다른_확인_단위를_거절한다() throws Exception {
		mockMvc.perform(receiptWithItems("""
				{"name":"계란","categoryCode":"DAIRY_EGG","amount":250,"confirmedUnit":"ML","storage":"FRIDGE"}
				""")).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors[0].field").value("items[0].confirmedUnit"));
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM receipts", Long.class)).isZero();
	}

	@Test
	void 묶음의_수량_누락과_단위_변경은_사진과_DB_저장_전에_거절한다() throws Exception {
		mockMvc.perform(receiptWithItems("""
				{"name":"양파","categoryCode":"VEGETABLE","purchaseQuantity":1,"storage":"PANTRY"},
				{"name":"달걀","categoryCode":"DAIRY_EGG","purchaseQuantity":1,"packageUnit":"PACK","storage":"FRIDGE"}
				""")).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"))
				.andExpect(jsonPath("$.fieldErrors[0].field").value("items[1].amount"));

		mockMvc.perform(receiptWithItems("""
				{"name":"닭가슴살","categoryCode":"MEAT","purchaseQuantity":2,"packageUnit":"PACK",
				 "amount":600,"confirmedUnit":"PACK","storage":"FRIDGE"}
				""")).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors[0].field").value("items[0].confirmedUnit"));

		for (String table : List.of("receipts", "receipt_items", "ingredients")) {
			assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM " + table, Long.class)).isZero();
		}
		try (var files = Files.list(imageDirectory())) {
			assertThat(files).isEmpty();
		}
	}

	@Test
	void 묶음의_팩당_개수와_직접_확인한_총량을_저장한다() throws Exception {
		mockMvc.perform(receiptWithItems("""
				{"name":"달걀","categoryCode":"DAIRY_EGG","purchaseQuantity":1,"packageUnit":"PACK",
				 "unitsPerPackage":30,"confirmedUnit":"EA","storage":"FRIDGE"},
				{"name":"닭가슴살","categoryCode":"MEAT","purchaseQuantity":2,"packageUnit":"PACK",
				 "amount":600,"confirmedUnit":"G","storage":"FRIDGE"}
				""")).andExpect(status().isCreated());

		for (String table : List.of("receipt_items", "ingredients")) {
			assertThat(jdbcTemplate.queryForList(
					"SELECT trim_scale(amount) || ':' || unit FROM " + table, String.class))
					.containsExactlyInAnyOrder("30:EA", "600:G");
		}
	}

	@Test
	void 단과_장_단위의_묶음은_전체_수량을_확인한_뒤_등록한다() throws Exception {
		mockMvc.perform(get("/api/v1/user/ingredient-units").param("name", "대파")
				.param("categoryCode", "VEGETABLE").cookie(accessToken(userId)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.unit").value("BUNCH"));
		mockMvc.perform(get("/api/v1/user/ingredient-units").param("name", "김")
				.param("categoryCode", "SEAFOOD").cookie(accessToken(userId)))
				.andExpect(status().isOk()).andExpect(jsonPath("$.unit").value("SHEET"));

		mockMvc.perform(receiptWithItems("""
				{"name":"대파","categoryCode":"VEGETABLE","purchaseQuantity":1,"packageUnit":"PACK","storage":"FRIDGE"}
				""")).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors[0].field").value("items[0].amount"));

		mockMvc.perform(receiptWithItems("""
				{"name":"김","categoryCode":"SEAFOOD","purchaseQuantity":2,"packageUnit":"PACK","storage":"PANTRY"}
				""")).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.fieldErrors[0].field").value("items[0].amount"));

		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM receipts", Long.class)).isZero();
		try (var files = Files.list(imageDirectory())) {
			assertThat(files).isEmpty();
		}

		mockMvc.perform(receiptWithItems("""
				{"name":"대파","categoryCode":"VEGETABLE","purchaseQuantity":2,"storage":"FRIDGE"},
				{"name":"김","categoryCode":"SEAFOOD","purchaseQuantity":3,"storage":"PANTRY"},
				{"name":"대파","categoryCode":"VEGETABLE","purchaseQuantity":1,"packageUnit":"PACK",
				 "amount":4,"confirmedUnit":"BUNCH","storage":"FRIDGE"},
				{"name":"김","categoryCode":"SEAFOOD","purchaseQuantity":2,"packageUnit":"PACK",
				 "amount":20,"confirmedUnit":"SHEET","storage":"PANTRY"}
				""")).andExpect(status().isCreated());

		for (String table : List.of("receipt_items", "ingredients")) {
			assertThat(jdbcTemplate.queryForList(
					"SELECT trim_scale(amount) || ':' || unit FROM " + table, String.class))
					.containsExactlyInAnyOrder("2:BUNCH", "3:SHEET", "4:BUNCH", "20:SHEET");
		}
	}

	@Test
	void 용량_없이_구매_수량과_직접_입력한_수량을_보내면_사전_단위로_저장한다() throws Exception {
		mockMvc.perform(receiptWithItems("""
				{"name":"삼겹살","categoryCode":"MEAT","purchaseQuantity":2,"amount":600,"storage":"FRIDGE"}
				""")).andExpect(status().isCreated());

		for (String table : List.of("receipt_items", "ingredients")) {
			assertThat(jdbcTemplate.queryForObject("SELECT trim_scale(amount) || ':' || unit FROM " + table,
					String.class)).isEqualTo("600:G");
		}
	}

	@Test
	void 사전과_용량의_단위가_다르고_수량도_없으면_문제_품목의_위치를_반환한다() throws Exception {
		mockMvc.perform(receiptWithItems("""
				{"name":"양파","categoryCode":"VEGETABLE","purchaseQuantity":1,"storage":"PANTRY"},
				{"name":"고추장","categoryCode":"SEASONING","storage":"PANTRY",
				 "volume":{"amount":500,"unit":"ML","scope":"TOTAL"}}
				""")).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"))
				.andExpect(jsonPath("$.fieldErrors[0].field").value("items[1].amount"))
				.andExpect(jsonPath("$.fieldErrors[0].message").value("구매한 전체 수량을 확인해 주세요."));
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM receipts", Long.class)).isZero();
	}

	@Test
	void 팩당_용량만으로_수량을_확정할_수_없으면_저장하지_않는다() throws Exception {
		mockMvc.perform(receiptWithItems("""
				{"name":"돼지고기","categoryCode":"MEAT","storage":"FRIDGE",
				 "volume":{"amount":500,"unit":"G","scope":"PER_PACK"}}
				""")).andExpect(status().isBadRequest());
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM receipts", Long.class)).isZero();
	}

	@Test
	void 구버전_선택_입력을_무시하고_최종_수량을_자동_차감한다() throws Exception {
		Long target = cartItem(userId, "5");
		mockMvc.perform(receiptWithItems("""
				{"name":"양파","categoryCode":"VEGETABLE","purchaseQuantity":2,"storage":"PANTRY",
				 "cartDeductions":[{"cartItemId":-1,"amount":100},{"cartItemId":-2,"amount":100}]}
				""")).andExpect(status().isCreated()).andExpect(jsonPath("$.cartRemovedCount").value(0));
		assertThat(cartAmount(target)).isEqualByComparingTo("3");
	}

	@Test
	void 장바구니를_부분_차감하고_공백을_정리한_최종_재료명을_사용한다() throws Exception {
		Long target = cartItem(userId, "5");
		mockMvc.perform(receiptWithItems(onionItem(2)))
				.andExpect(status().isCreated()).andExpect(jsonPath("$.cartRemovedCount").value(0));
		assertThat(cartAmount(target)).isEqualByComparingTo("3");
		assertThat(jdbcTemplate.queryForObject("SELECT name FROM ingredients", String.class)).isEqualTo("양파");
	}

	@Test
	void 팩당_무게를_환산한_최종_등록량으로_장바구니를_차감한다() throws Exception {
		Long target = cartItem(userId, "SEASONING", "고추장", "G", "1000");
		mockMvc.perform(receiptWithItems("""
				{"name":"고추장","categoryCode":"SEASONING","purchaseQuantity":2,"packageUnit":"PACK","storage":"PANTRY",
				 "volume":{"amount":300,"unit":"G","scope":"PER_PACK"}}
				""")).andExpect(status().isCreated()).andExpect(jsonPath("$.cartRemovedCount").value(0));
		assertThat(cartAmount(target)).isEqualByComparingTo("400");
	}

	@Test
	void 여러_품목의_같은_이름과_단위는_합산해_삭제하고_이벤트에도_한_건을_기록한다() throws Exception {
		cartItem(userId, "3");
		mockMvc.perform(receiptWithItems(onionItem(1) + "," + onionItem(2)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.ingredientCount").value(2))
				.andExpect(jsonPath("$.cartRemovedCount").value(1));
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM cart_items", Long.class)).isZero();
		awaitEventWrites();
		assertThat(jdbcTemplate.queryForObject("""
				SELECT (properties->>'cart_removed_count')::int FROM events WHERE event_name = 'receipt_saved'
				""", Integer.class)).isEqualTo(1);
	}

	@Test
	void 참기름_한큰술은_320ml_영수증으로_삭제되고_냉장고에는_구매량을_저장한다() throws Exception {
		cartItem(userId, "SEASONING", "참기름", "TBSP", "1");
		mockMvc.perform(receiptWithItems("""
				{"name":"참기름","categoryCode":"SEASONING","amount":320,"storage":"PANTRY"}
				""")).andExpect(status().isCreated()).andExpect(jsonPath("$.cartRemovedCount").value(1));
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM cart_items", Long.class)).isZero();
		assertThat(jdbcTemplate.queryForObject("SELECT trim_scale(amount) || ':' || unit FROM ingredients", String.class))
				.isEqualTo("320:ML");
		awaitEventWrites();
		assertThat(jdbcTemplate.queryForObject("SELECT (properties->>'cart_removed_count')::int FROM events WHERE event_name='receipt_saved'", Integer.class)).isEqualTo(1);
	}

	@Test
	void 참기름_한큰술에서_5ml를_구매하면_잔량10ml를_정확히_보존한다() throws Exception {
		Long id = cartItem(userId, "SEASONING", "참기름", "TBSP", "1");
		mockMvc.perform(receiptWithItems("""
				{"name":"참기름","categoryCode":"SEASONING","amount":5,"storage":"PANTRY"}
				""")).andExpect(status().isCreated()).andExpect(jsonPath("$.cartRemovedCount").value(0));
		assertThat(cartAmount(id)).isEqualByComparingTo("10");
		assertThat(jdbcTemplate.queryForObject("SELECT unit FROM cart_items WHERE id=?", String.class, id)).isEqualTo("ML");
	}

	@Test
	void 장바구니_잔량을_초과해도_잔량까지만_차감하고_다른_사용자의_행은_유지한다() throws Exception {
		cartItem(userId, "1");
		Long other = cartItem(createUser(), "2");
		mockMvc.perform(receiptWithItems(onionItem(2))).andExpect(status().isCreated())
				.andExpect(jsonPath("$.cartRemovedCount").value(1));
		assertThat(cartAmount(other)).isEqualByComparingTo("2");
		assertThat(jdbcTemplate.queryForObject("SELECT amount FROM receipt_items", BigDecimal.class))
				.isEqualByComparingTo("2");
	}

	@Test
	void 자동_차감_실패는_영수증과_품목과_냉장고와_장바구니와_사진을_롤백한다() throws Exception {
		Long target = cartItem(userId, "5");
		doAnswer(invocation -> {
			invocation.callRealMethod();
			throw new BusinessException(ErrorCode.INVALID_INPUT);
		}).when(cartDeductionService).deductAutomatically(userId,
				List.of(new AutomaticCartDeductionCommand("양파", BigDecimal.valueOf(2), IngredientUnit.EA)));

		mockMvc.perform(receiptWithItems(onionItem(2), """
				"ocrStats":{"ocrItemCount":1,"editedItemCount":0,"deletedItemCount":0,"addedItemCount":0,"durationSec":20},
				""")).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		assertThat(cartAmount(target)).isEqualByComparingTo("5");
		awaitEventWrites();
		for (String table : List.of("receipts", "receipt_items", "ingredients", "events")) {
			assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM " + table, Long.class)).isZero();
		}
		try (var files = Files.list(imageDirectory())) {
			assertThat(files).isEmpty();
		}
	}

	@Test
	void PACK으로_등록하면_동일한_이름의_G_장바구니를_유지한다() throws Exception {
		Long target = cartItem(userId, "ETC", "과자", "G", "500");
		mockMvc.perform(receiptWithItems("""
				{"name":"과자","categoryCode":"ETC","purchaseQuantity":1,"packageUnit":"PACK","storage":"PANTRY"}
				""")).andExpect(status().isCreated())
				.andExpect(jsonPath("$.ingredientCount").value(1))
				.andExpect(jsonPath("$.cartRemovedCount").value(0));

		assertThat(cartAmount(target)).isEqualByComparingTo("500");
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM receipts", Long.class)).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("SELECT unit FROM ingredients", String.class)).isEqualTo("PACK");
	}

	@Test
	void 쌀_300g필요량을_1kg구매로_삭제하고_구매전량을_냉장고에_저장한다() throws Exception {
		cartItem(userId, "GRAIN", "쌀", "G", "300");
		mockMvc.perform(receiptWithItems("""
				{"name":"쌀","categoryCode":"GRAIN","amount":1,"storage":"PANTRY"}
				""")).andExpect(status().isCreated()).andExpect(jsonPath("$.cartRemovedCount").value(1));
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM cart_items", Long.class)).isZero();
		assertThat(jdbcTemplate.queryForObject("SELECT trim_scale(amount) || ':' || unit FROM ingredients", String.class))
				.isEqualTo("1:KG");
	}

	@Test
	void 정밀도초과_잔량은_유지해도_영수증과_냉장고는_구매량전체를_등록한다() throws Exception {
		Long id = cartItem(userId, "SEASONING", "고추장", "KG", "1");
		mockMvc.perform(receiptWithItems("""
				{"name":"고추장","categoryCode":"SEASONING","amount":0.5,"storage":"PANTRY"}
				""")).andExpect(status().isCreated())
				.andExpect(jsonPath("$.ingredientCount").value(1))
				.andExpect(jsonPath("$.cartRemovedCount").value(0));
		assertThat(cartAmount(id)).isEqualByComparingTo("1");
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM receipts", Long.class)).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("SELECT trim_scale(amount) || ':' || unit FROM ingredients", String.class))
				.isEqualTo("0.5:G");
	}

	@Test
	void 저장된_고춧가루_g필요량만_차감하고_기존_ml은_유지한다() throws Exception {
		cartItem(userId, "SEASONING", "고춧가루", "G", "7.5");
		Long ml = cartItem(userId, "SEASONING", "고춧가루", "ML", "15");
		mockMvc.perform(receiptWithItems("""
				{"name":"고춧가루","categoryCode":"SEASONING","amount":500,"storage":"PANTRY"}
				""")).andExpect(status().isCreated()).andExpect(jsonPath("$.cartRemovedCount").value(1));
		assertThat(cartAmount(ml)).isEqualByComparingTo("15");
		assertThat(jdbcTemplate.queryForObject("SELECT trim_scale(amount) || ':' || unit FROM ingredients", String.class))
				.isEqualTo("500:G");
	}

	@Test
	void 번호있는_구매를_재등록해도_환산차감은_두번_반영하지않는다() throws Exception {
		Long id = cartItem(userId, "GRAIN", "쌀", "G", "1500");
		String items = """
				{"name":"쌀","categoryCode":"GRAIN","amount":1,"storage":"PANTRY"}
				""";
		String extra = "\"receiptNumber\":\"unit-conversion-633\",";
		var first = mockMvc.perform(receiptWithItems(items, extra))
				.andExpect(status().isCreated()).andExpect(jsonPath("$.ingredientCount").value(1)).andReturn();
		Number receiptId = JsonPath.read(first.getResponse().getContentAsString(), "$.receiptId");
		assertThat(cartAmount(id)).isEqualByComparingTo("500");
		mockMvc.perform(delete("/api/v1/user/receipts/" + receiptId).cookie(accessToken(userId)))
				.andExpect(status().isNoContent());
		mockMvc.perform(receiptWithItems(items, extra)).andExpect(status().isCreated())
				.andExpect(jsonPath("$.ingredientCount").value(0))
				.andExpect(jsonPath("$.cartRemovedCount").value(0));
		assertThat(cartAmount(id)).isEqualByComparingTo("500");
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM ingredients", Long.class)).isEqualTo(1);
	}

	private Long cartItem(Long owner, String amount) {
		return cartItem(owner, "VEGETABLE", "양파", "EA", amount);
	}

	private Long cartItem(Long owner, String category, String name, String unit, String amount) {
		var now = LocalDateTime.now(clock);
		return jdbcTemplate.queryForObject("""
				INSERT INTO cart_items (user_id, category_id, name, amount, unit, created_at, updated_at)
				VALUES (?, ?, ?, ?, ?, ?, ?) RETURNING id
				""", Long.class, owner, categoryId(category), name, new BigDecimal(amount), unit, now, now);
	}

	private BigDecimal cartAmount(Long id) {
		return jdbcTemplate.queryForObject("SELECT amount FROM cart_items WHERE id = ?", BigDecimal.class, id);
	}

	private String onionItem(int amount) {
		return """
				{"name":" 양파 ","categoryCode":"VEGETABLE","purchaseQuantity":%d,"storage":"PANTRY"}
				""".formatted(amount);
	}

	private MockMultipartHttpServletRequestBuilder receiptWithItems(String items) {
		return receiptWithItems(items, "");
	}

	private MockMultipartHttpServletRequestBuilder receiptWithItems(String items, String statsField) {
		String payload = """
				{"purchasedOn":"2026-03-04","storeName":"동네마트",%s"items":[%s]}
				""".formatted(statsField, items);
		var request = multipart("/api/v1/user/receipts")
				.file(new MockMultipartFile("image", "receipt.png", "image/png", new byte[] {1, 2, 3}))
				.file(new MockMultipartFile("payload", "", "application/json", payload.getBytes(StandardCharsets.UTF_8)));
		return request.cookie(accessToken(userId));
	}

	@Test
	void 잘못된_요청은_저장_전에_거절한다() throws Exception {
		mockMvc.perform(request("양파", "가".repeat(51))).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.code").value("INVALID_INPUT"))
				.andExpect(jsonPath("$.fieldErrors[0].field").value("items[1].name"));
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM receipts", Long.class)).isZero();
		mockMvc.perform(request("양파", "우유")).andExpect(status().isCreated());
	}

	@Test
	void 구매일이_정확히_6개월_전인_영수증은_등록한다() throws Exception {
		clock.advance(Duration.ofDays(184)); // 3월 4일 → 9월 4일
		mockMvc.perform(request("양파", "우유")).andExpect(status().isCreated());
	}

	@Test
	void 구매일이_6개월보다_하루_더_지난_영수증은_저장_전에_거절한다() throws Exception {
		clock.advance(Duration.ofDays(185)); // 3월 4일 → 9월 5일
		mockMvc.perform(request("양파", "우유")).andExpect(status().is(422))
				.andExpect(jsonPath("$.code").value("RECEIPT_TOO_OLD"));
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM receipts", Long.class)).isZero();
		try (var files = Files.list(imageDirectory())) {
			assertThat(files).isEmpty();
		}
	}

	@Test
	void 같은_영수증을_동시_등록해도_한_번만_저장한다() throws Exception {
		var start = new CyclicBarrier(2);
		try (var executor = Executors.newFixedThreadPool(2)) {
			var requests = executor.<Integer>invokeAll(List.of(
					() -> registerAfter(start), () -> registerAfter(start)), 15, TimeUnit.SECONDS);
			assertThat(List.of(requests.get(0).get(), requests.get(1).get()))
					.containsExactlyInAnyOrder(201, 409);
		}
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM receipts", Long.class)).isEqualTo(1);

		awaitEventWrites();
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM ingredients", Long.class)).isEqualTo(2);
		assertThat(jdbcTemplate.queryForList("SELECT event_name FROM events", String.class))
				.containsExactlyInAnyOrder("receipt_saved", "ingredient_added", "ingredient_added");
		try (var files = Files.list(imageDirectory())) {
			assertThat(files.count()).isEqualTo(1);
		}
	}

	@Test
	void 영수증_중복은_사용자별로_검사한다() throws Exception {
		mockMvc.perform(request("양파", "우유")).andExpect(status().isCreated());
		mockMvc.perform(receiptRequest("양파", "우유").cookie(accessToken(createUser())))
				.andExpect(status().isCreated());
		mockMvc.perform(request("양파", "우유")).andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("RECEIPT_DUPLICATE"));
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM receipts", Long.class)).isEqualTo(2);
	}

	@Test
	void 영수증_번호가_없으면_같은_날의_품목명을_순서와_관계없이_비교한다() throws Exception {
		mockMvc.perform(request("양파", "우유")).andExpect(status().isCreated());
		mockMvc.perform(receiptRequest("우유", "양파", "").cookie(accessToken(userId)))
				.andExpect(status().isConflict())
				.andExpect(jsonPath("$.code").value("RECEIPT_DUPLICATE"));
		mockMvc.perform(receiptRequest("당근", "우유", "").cookie(accessToken(userId)))
				.andExpect(status().isCreated());
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM receipts", Long.class)).isEqualTo(2);
	}

	@Test
	void 번호_있는_영수증은_삭제_후_재등록해도_냉장고와_장바구니를_다시_반영하지_않는다() throws Exception {
		Long cartId = cartItem(userId, "2");
		String numberedWithCart = """
				{
				  "purchasedOn": "2026-03-04",
				  "purchasedTime": "14:25:00",
				  "receiptNumber": "000123",
				  "storeName": "동네마트",
				  "items": [%s]
				}
				""".formatted(onionItem(1));
		var first = mockMvc.perform(multipart("/api/v1/user/receipts")
				.file(new MockMultipartFile("image", "receipt.png", "image/png", new byte[] {1, 2, 3}))
				.file(new MockMultipartFile("payload", "", "application/json",
						numberedWithCart.getBytes(StandardCharsets.UTF_8)))
				.cookie(accessToken(userId)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.ingredientCount").value(1))
				.andExpect(jsonPath("$.cartRemovedCount").value(0))
				.andReturn();
		Number receiptId = JsonPath.read(first.getResponse().getContentAsString(), "$.receiptId");
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM ingredients", Long.class)).isEqualTo(1);
		assertThat(cartAmount(cartId)).isEqualByComparingTo("1");
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM receipt_first_applications", Long.class))
				.isEqualTo(1);
		LocalDateTime markedAt = jdbcTemplate.queryForObject(
				"SELECT created_at FROM receipt_first_applications", LocalDateTime.class);

		mockMvc.perform(delete("/api/v1/user/receipts/" + receiptId).cookie(accessToken(userId)))
				.andExpect(status().isNoContent());
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM receipts", Long.class)).isZero();
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM ingredients", Long.class)).isEqualTo(1);

		Long cartAgain = cartItem(userId, "3");
		String numberedWithOtherCart = """
				{
				  "purchasedOn": "2026-03-04",
				  "purchasedTime": "14:25:00",
				  "receiptNumber": "000123",
				  "storeName": "동네마트",
				  "ocrStats":{"ocrItemCount":2,"editedItemCount":0,"deletedItemCount":0,"addedItemCount":0,"durationSec":35},
				  "items": [
				    {"name":"양파","categoryCode":"VEGETABLE","amount":2,"price":2000,"storage":"PANTRY"},
				    {"name":"우유","categoryCode":"DAIRY_EGG","amount":1,"price":2500,"storage":"FRIDGE"}
				  ]
				}
				""";
		mockMvc.perform(multipart("/api/v1/user/receipts")
				.file(new MockMultipartFile("image", "receipt.png", "image/png", new byte[] {1, 2, 3}))
				.file(new MockMultipartFile("payload", "", "application/json",
						numberedWithOtherCart.getBytes(StandardCharsets.UTF_8)))
				.cookie(accessToken(userId)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.ingredientCount").value(0))
				.andExpect(jsonPath("$.cartRemovedCount").value(0));
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM receipts", Long.class)).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM ingredients", Long.class)).isEqualTo(1);
		assertThat(cartAmount(cartAgain)).isEqualByComparingTo("3");
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM receipt_first_applications", Long.class))
				.isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject("SELECT created_at FROM receipt_first_applications", LocalDateTime.class))
				.isEqualTo(markedAt);
		awaitEventWrites();
		assertThat(jdbcTemplate.queryForObject("""
				SELECT (properties->>'duration_sec')::int FROM events
				 WHERE event_name = 'receipt_saved' AND properties->>'registered_count' = '0'
				""", Integer.class)).isEqualTo(35);
	}

	@Test
	void 번호_없는_영수증은_삭제_후_재등록하면_냉장고를_다시_반영한다() throws Exception {
		mockMvc.perform(receiptRequest("양파", "우유", "").cookie(accessToken(userId)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.ingredientCount").value(2));
		Long receiptId = jdbcTemplate.queryForObject("SELECT id FROM receipts", Long.class);
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM ingredients", Long.class)).isEqualTo(2);
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM receipt_first_applications", Long.class))
				.isZero();

		mockMvc.perform(delete("/api/v1/user/receipts/" + receiptId).cookie(accessToken(userId)))
				.andExpect(status().isNoContent());

		mockMvc.perform(receiptRequest("양파", "우유", "").cookie(accessToken(userId)))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.ingredientCount").value(2));
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM ingredients", Long.class)).isEqualTo(4);
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM receipt_first_applications", Long.class))
				.isZero();
	}

	@Test
	void 인증_또는_필수_요청이_없으면_등록하지_않는다() throws Exception {
		mockMvc.perform(multipart("/api/v1/user/receipts"))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(multipart("/api/v1/user/receipts").cookie(accessToken(userId)))
				.andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("INVALID_INPUT"));
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM receipts", Long.class)).isZero();
	}

	private int registerAfter(CyclicBarrier start) throws Exception {
		start.await(5, TimeUnit.SECONDS);
		return mockMvc.perform(request("양파", "우유").header("Origin", "http://localhost:3000"))
				.andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:3000"))
				.andReturn().getResponse().getStatus();
	}

	@Test
	void 재료_등록에_실패하면_영수증과_사진을_정리한다() throws Exception {
		// HTTP 검증을 거치지 않고 긴 이름을 넘겨, 저장 도중 재료 쪽에서 실패하게 한다.
		var item = new RegisterReceiptUseCase.ItemRequest("가".repeat(51), IngredientCategoryCode.VEGETABLE,
				BigDecimal.ONE, null, StorageLocation.PANTRY, null, null, null, null, null, null);
		var command = new RegisterReceiptUseCase.Command(LocalDate.of(2026, 3, 4), "동네마트", null, null, null,
				List.of(item), null);
		assertThatThrownBy(() -> registerReceiptUseCase.register(userId, new ByteArrayInputStream(new byte[] {1}), command))
				.isInstanceOf(BusinessException.class);
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM receipts", Long.class)).isZero();
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM receipt_items", Long.class)).isZero();
		awaitEventWrites();
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM events", Long.class)).isZero();
		try (var files = Files.list(imageDirectory())) {
			assertThat(files).isEmpty();
		}
	}

	// 재료 사전은 테스트 사이에 비워지지 않는 기준 데이터라 이미지를 바꾼 이름은 원래 값으로 되돌린다(#542).
	private final java.util.Map<String, String> originalCatalogImages = new java.util.HashMap<>();

	@AfterEach
	void restoreCatalogImages() {
		originalCatalogImages.forEach((name, url) ->
				jdbcTemplate.update("UPDATE ingredient_catalog SET image_url = ? WHERE name = ?", url, name));
	}

	private void setCatalogImage(String name, String imageUrl) {
		if (!originalCatalogImages.containsKey(name)) {
			originalCatalogImages.put(name, jdbcTemplate.queryForObject(
					"SELECT image_url FROM ingredient_catalog WHERE name = ?", String.class, name));
		}
		jdbcTemplate.update("UPDATE ingredient_catalog SET image_url = ? WHERE name = ?", imageUrl, name);
		clearIngredientCatalogCache();
	}

	private String imageUrlOf(String ingredientName, int ordinal) {
		return jdbcTemplate.queryForList("SELECT image_url FROM ingredients WHERE name = ? ORDER BY id",
				String.class, ingredientName).get(ordinal);
	}

	@Test
	void 영수증으로_등록한_재료는_등록_시점_사전_이미지를_저장하고_사전이_바뀌어도_이전_재료는_그대로다() throws Exception {
		setCatalogImage("양파", "/images/ingredients/onion-v1.png");
		setCatalogImage("우유", null);

		mockMvc.perform(request("양파", "우유")).andExpect(status().isCreated());

		setCatalogImage("양파", "/images/ingredients/onion-v2.png");
		mockMvc.perform(receiptRequest("양파", "우유", "000124").cookie(accessToken(userId)))
				.andExpect(status().isCreated());

		assertThat(imageUrlOf("양파", 0)).isEqualTo("/images/ingredients/onion-v1.png");
		assertThat(imageUrlOf("양파", 1)).isEqualTo("/images/ingredients/onion-v2.png");
		// 사전에 이미지가 없으면 스냅샷도 없고 응답은 카테고리 이미지로 대체한다.
		assertThat(imageUrlOf("우유", 0)).isNull();
		// 같은 소비기한이면 목록에서 한 줄로 묶이므로(#614) 두 번째 양파의 소비기한을 하루 미뤄 따로 보이게 한다.
		jdbcTemplate.update("UPDATE ingredients SET expiration_date = expiration_date + 1 WHERE id = "
				+ "(SELECT max(id) FROM ingredients WHERE name = '양파')");
		mockMvc.perform(get("/api/v1/user/ingredients").cookie(accessToken(userId)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items[?(@.name == '양파')].imageUrl").value(
						org.hamcrest.Matchers.containsInAnyOrder("/images/ingredients/onion-v1.png",
								"/images/ingredients/onion-v2.png")))
				.andExpect(jsonPath("$.items[?(@.name == '우유')].imageUrl").value(
						org.hamcrest.Matchers.everyItem(org.hamcrest.Matchers.is("/images/categories/dairy-egg.png"))));
	}

	private MockMultipartHttpServletRequestBuilder request(String selectedName, String otherName) {
		return receiptRequest(selectedName, otherName).cookie(accessToken(userId));
	}

	private Cookie accessToken(Long ownerId) {
		return new Cookie("ACCESS_TOKEN", jwtTokens.issueAccessToken(ownerId, UserRole.USER));
	}

	private MockMultipartHttpServletRequestBuilder receiptRequest(String selectedName, String otherName) {
		return receiptRequest(selectedName, otherName, "000123");
	}

	private MockMultipartHttpServletRequestBuilder receiptRequest(String selectedName, String otherName,
			String receiptNumber) {
		String payload = """
				{
				  "purchasedOn": "2026-03-04",
				  "purchasedTime": "14:25:00",
				  "receiptNumber": "%s",
				  "storeName": "동네마트",
				  "items": [
				    {"name":"%s","categoryCode":"VEGETABLE","amount":2,"price":2000,"storage":"PANTRY"},
				    {"name":"%s","categoryCode":"DAIRY_EGG","amount":1,"price":2500,"storage":"FRIDGE"}
				  ]
				}
				""".formatted(receiptNumber, selectedName, otherName);
		var request = multipart("/api/v1/user/receipts")
				.file(new MockMultipartFile("image", "receipt.png", "image/png", new byte[] {1, 2, 3}))
				.file(new MockMultipartFile("payload", "", "application/json", payload.getBytes(StandardCharsets.UTF_8)));
		return request;
	}
}
