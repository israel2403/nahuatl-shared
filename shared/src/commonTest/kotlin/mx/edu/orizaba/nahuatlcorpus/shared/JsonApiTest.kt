package mx.edu.orizaba.nahuatlcorpus.shared

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.seconds
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.*
import mx.edu.orizaba.nahuatlcorpus.shared.api.*
import mx.edu.orizaba.nahuatlcorpus.shared.domain.*
import mx.edu.orizaba.nahuatlcorpus.shared.jsonapi.*

class JsonApiTest {
    @Test
    fun contractFixturesRoundTripAsDocumentsAndTypedResources() {
        assertEquals(9, contractFixtures.size)
        for ((name, text) in contractFixtures) {
            val expected = Json.parseToJsonElement(text)
            val document = JsonApiJson.decodeFromString<JsonApiDocument>(text)
            assertEquals(expected, JsonApiJson.encodeToJsonElement(document), name)
            when (name) {
                "contributions" -> roundTrip<ContributionAttributes>(document.data)
                "takes" -> roundTrip<TakeAttributes>(document.data)
                "users" -> roundTrip<UserAttributes>(document.data)
                "sessions" -> roundTrip<SessionAttributes>(document.data)
                "categories" -> roundTrip<List<ResourceObject<CategoryAttributes>>>(document.data, collection = true)
                "variants" -> roundTrip<List<ResourceObject<VariantAttributes>>>(document.data, collection = true)
                else -> assertNotNull(document.errors)
            }
        }
    }

    private inline fun <reified A> roundTrip(data: JsonElement?, collection: Boolean = false) {
        assertNotNull(data)
        val roundTrip = if (collection) JsonApiJson.encodeToJsonElement(JsonApiJson.decodeFromJsonElement<A>(data))
        else JsonApiJson.encodeToJsonElement(JsonApiJson.decodeFromJsonElement<ResourceObject<A>>(data))
        assertEquals(data, roundTrip)
    }

    @Test
    fun strictDocumentAndNullLinkage() {
        assertEquals("application/vnd.api+json", JSON_API_MEDIA_TYPE)
        assertFailsWith<IllegalArgumentException> {
            JsonApiJson.decodeFromString<JsonApiDocument>("""{"data":{},"errors":[]}""")
        }
        assertFailsWith<SerializationException> {
            JsonApiJson.decodeFromString<JsonApiDocument>("""{"data":[],"unknown":3}""")
        }
        val empty = """{"data":null,"jsonapi":{"version":"1.1"}}"""
        assertEquals(Json.parseToJsonElement(empty),
            JsonApiJson.encodeToJsonElement(JsonApiJson.decodeFromString<JsonApiDocument>(empty)))
        val relationship = """{"data":null}"""
        assertEquals(Json.parseToJsonElement(relationship),
            JsonApiJson.encodeToJsonElement(JsonApiJson.decodeFromString<Relationship>(relationship)))
        assertEquals("1.1", JsonApiJson.decodeFromString<JsonApiDocument>("""{"data":[]}""").jsonapi.version)
    }

    @Test
    fun mapsContributionTakeAndUserValues() {
        val contribution = fixture<ContributionAttributes>("contributions")
        val draft = assertIs<Outcome.Success<ContributionDraft>>(contribution.toDraft()).value
        assertEquals("naturaleza", draft.categoryCode)
        assertEquals("zongolica-ver", draft.variantCode)
        val id = contribution.contributionId().getOrNull()
        assertNotNull(id)
        val resource = draft.toResource(id, recordedAt = "2026-12-07T23:15:05Z")
        assertEquals(id.value, resource.id)
        assertEquals(draft, resource.toDraft().getOrNull())
        assertEquals(Outcome.Failure(ErrorCode.RESOURCE_TYPE_CONFLICT), resource.copy(type = "users").toDraft())
        assertEquals(Outcome.Failure(ErrorCode.INVALID_DOCUMENT), resource.copy(attributes = null).toDraft())
        val take = assertNotNull(fixture<TakeAttributes>("takes").attributes)
        val key = assertNotNull(take.toTakeKey().getOrNull())
        assertEquals(take.number, key.number.value)
        assertEquals(take.sha256, key.sha256.toHex())
        assertEquals(take, take.copy(number = 0, sha256 = "").withTakeKey(key))
        assertEquals(Outcome.Failure(ErrorCode.INVALID_VALUE), take.copy(sha256 = "").toTakeKey())
        val user = fixture<UserAttributes>("users")
        val session = fixture<SessionAttributes>("sessions")
        assertEquals(user.userId().getOrNull(), session.sessionUserId().getOrNull())
        assertNotNull(session.sessionUserId().getOrNull())
        assertEquals(Outcome.Failure(ErrorCode.INVALID_VALUE), session.copy(relationships = null).sessionUserId())
        val fallback = """{"type":"users","attributes":{"fullname":"Example","email":"test@example.invalid"}}"""
        assertNull(JsonApiJson.decodeFromString<ResourceObject<UserAttributes>>(fallback).attributes?.roles)
    }

    private inline fun <reified A> fixture(name: String): ResourceObject<A> {
        val text = contractFixtures.getValue(name)
        val document = JsonApiJson.decodeFromString<JsonApiDocument>(text)
        return JsonApiJson.decodeFromJsonElement(assertNotNull(document.data))
    }

    @Test
    fun catalogMatchesEnumAndClassificationUsesSafeInputs() {
        val rows = Json.parseToJsonElement(errorCatalogJson()).jsonArray
        assertEquals(ErrorCode.entries.map { it.name }, rows.map { it.jsonObject.getValue("code").jsonPrimitive.content })
        for ((row, code) in rows.zip(ErrorCode.entries)) {
            assertEquals(code.httpStatus, row.jsonObject.getValue("status").jsonPrimitive.int)
            assertEquals(code.title, row.jsonObject.getValue("title").jsonPrimitive.content)
        }
        val conflict = JsonApiJson.decodeFromString<JsonApiDocument>(contractFixtures.getValue("conflict-error"))
        val validation = JsonApiJson.decodeFromString<JsonApiDocument>(contractFixtures.getValue("validation-errors"))
        assertEquals(ApiFailure.Conflict(ErrorCode.RESOURCE_ALREADY_EXISTS, buildJsonObject { put("sameContent", true) }),
            ApiFailure.from(409, conflict, null))
        assertEquals(ApiFailure.Validation(listOf(
            FieldError(ErrorCode.REQUIRED_FIELD, ErrorSource(pointer = "/data/attributes/nahuatlText")),
            FieldError(ErrorCode.DIGEST_MISMATCH, ErrorSource(header = "Content-Digest")),
        )), ApiFailure.from(422, validation, null))
        assertEquals(ApiFailure.Unauthenticated, ApiFailure.from(401, null, null))
        assertEquals(ApiFailure.Forbidden(ErrorCode.INSUFFICIENT_ROLE), ApiFailure.from(403, null, null))
        assertEquals(ApiFailure.NotFound, ApiFailure.from(404, null, null))
        assertEquals(ApiFailure.RateLimited(5.seconds), ApiFailure.from(429, null, 5.seconds))
        assertEquals(ApiFailure.Transient("HTTP 503"), ApiFailure.from(503, null, null))
        assertEquals(ApiFailure.Unexpected(409, null), ApiFailure.from(409, null, null))
        assertEquals(ApiFailure.Unexpected(400, null),
            ApiFailure.from(400, JsonApiDocument(errors = listOf(ErrorObject(code = "FUTURE"))), null))
    }

    @Test
    fun outcomeComposesSuccessesAndPreservesErrors() {
        val success: Outcome<Int, String> = Outcome.Success(2)
        val failure: Outcome<Int, String> = Outcome.Failure("bad")
        assertEquals(Outcome.Success(4), success.map { it * 2 })
        assertEquals(Outcome.Failure("bad"), failure.map { error("unreachable") })
        assertEquals(Outcome.Success(4), success.flatMap { Outcome.Success(it * 2) })
        assertEquals(Outcome.Failure("bad"), failure.flatMap { error("unreachable") })
        assertEquals("2", success.fold(Int::toString, { it }))
        assertEquals("bad", failure.fold(Int::toString, { it }))
        assertEquals(2, success.getOrNull())
        assertNull(failure.getOrNull())
    }

    @Test
    fun onePhoneAndUpdateCodesAreClassifiedWithTheirDetails() {
        val meta = buildJsonObject { put("deviceName", "Moto G"); put("pendingUploads", 3) }
        val inUse = JsonApiDocument(errors = listOf(ErrorObject(code = "DEVICE_IN_USE", meta = meta)))
        assertEquals(ApiFailure.Conflict(ErrorCode.DEVICE_IN_USE, meta), ApiFailure.from(409, inUse, null))
        val ended = JsonApiDocument(errors = listOf(ErrorObject(code = "UPLOAD_PERIOD_ENDED")))
        assertEquals(ApiFailure.Forbidden(ErrorCode.UPLOAD_PERIOD_ENDED), ApiFailure.from(403, ended, null))
        val update = JsonApiDocument(errors = listOf(ErrorObject(code = "APP_UPDATE_REQUIRED")))
        assertEquals(ApiFailure.Unexpected(426, ErrorCode.APP_UPDATE_REQUIRED), ApiFailure.from(426, update, null))
    }
}
