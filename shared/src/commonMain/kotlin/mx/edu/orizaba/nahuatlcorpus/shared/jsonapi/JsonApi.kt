package mx.edu.orizaba.nahuatlcorpus.shared.jsonapi

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.decodeFromJsonElement

/** JSON:API representation media type. */
public const val JSON_API_MEDIA_TYPE: String = "application/vnd.api+json"

/** Strict JSON:API codec. Callers can derive a codec for tolerant response decoding. */
public val JsonApiJson: Json = Json { explicitNulls = false }

/**
 * Top-level JSON:API document. [data] accepts a resource, an array, or JsonNull.
 * Construct typed resources separately and encode them to JSON for [data] and [included].
 * @property errors Errors in an error response.
 * @property meta Document metadata.
 * @property links Document links.
 * @property included Related resources.
 * @property jsonapi Advertised protocol version.
 */
@Serializable(with = DocumentSerializer::class)
public data class JsonApiDocument(
    val data: JsonElement? = null,
    val errors: List<ErrorObject>? = null,
    val meta: JsonObject? = null,
    val links: JsonObject? = null,
    val included: List<ResourceObject<JsonObject>>? = null,
    val jsonapi: JsonApiVersion = JsonApiVersion(),
) {
    init {
        require(data == null || errors == null) { "JSON:API data and errors are mutually exclusive" }
    }
}

/** Protocol information. @property version JSON:API version. */
@Serializable
public data class JsonApiVersion(@EncodeDefault val version: String = "1.1")

/**
 * JSON:API resource object.
 * @property type Resource type.
 * @property id Resource identifier, omitted in client requests without an ID.
 * @property attributes Resource-specific fields.
 * @property relationships Named resource relationships.
 * @property meta Resource metadata.
 * @property links Resource links.
 */
@Serializable
public data class ResourceObject<A>(
    val type: String,
    val id: String? = null,
    val attributes: A? = null,
    val relationships: Map<String, Relationship>? = null,
    val meta: JsonObject? = null,
    val links: JsonObject? = null,
)

/** Resource linkage. @property type Resource type. @property id Resource identifier.
 * @property meta Linkage metadata.
 */
@Serializable
public data class ResourceIdentifier(val type: String, val id: String, val meta: JsonObject? = null)

/**
 * Resource relationship.
 * @property data Linkage object, an array, or JsonNull for an empty to-one relationship.
 * @property links Relationship links.
 * @property meta Relationship metadata.
 */
@Serializable(with = RelationshipSerializer::class)
public data class Relationship(
    val data: JsonElement? = null,
    val links: JsonObject? = null,
    val meta: JsonObject? = null,
)

/**
 * A JSON:API error. Unrecognized [code] strings are retained for forward compatibility.
 * @property id Correlation identifier.
 * @property status HTTP status as a string.
 * @property code Machine-readable code.
 * @property title Stable short description.
 * @property detail Information for developers.
 * @property source Error location.
 * @property meta Error metadata.
 */
@Serializable
public data class ErrorObject(
    val id: String? = null,
    val status: String? = null,
    val code: String? = null,
    val title: String? = null,
    val detail: String? = null,
    val source: ErrorSource? = null,
    val meta: JsonObject? = null,
)

/**
 * Error location. @property pointer JSON Pointer into the request body.
 * @property parameter Query parameter name. @property header Request header name.
 */
@Serializable
public data class ErrorSource(
    val pointer: String? = null,
    val parameter: String? = null,
    val header: String? = null,
)

@Serializable
@SerialName("mx.edu.orizaba.nahuatlcorpus.shared.jsonapi.JsonApiDocument")
private data class DocumentWire(
    val data: JsonElement? = null,
    val errors: List<ErrorObject>? = null,
    val meta: JsonObject? = null,
    val links: JsonObject? = null,
    val included: List<ResourceObject<JsonObject>>? = null,
    @EncodeDefault val jsonapi: JsonApiVersion = JsonApiVersion(),
)

private object DocumentSerializer : KSerializer<JsonApiDocument> {
    private val wire = DocumentWire.serializer()
    override val descriptor: SerialDescriptor = wire.descriptor

    override fun serialize(encoder: Encoder, value: JsonApiDocument) {
        encoder.encodeSerializableValue(wire, DocumentWire(
            value.data, value.errors, value.meta, value.links, value.included, value.jsonapi,
        ))
    }

    override fun deserialize(decoder: Decoder): JsonApiDocument {
        val (value, explicitNull) = decoder.decodeWire(wire)
        return JsonApiDocument(
            if (explicitNull) JsonNull else value.data,
            value.errors, value.meta, value.links, value.included, value.jsonapi,
        )
    }
}

@Serializable
@SerialName("mx.edu.orizaba.nahuatlcorpus.shared.jsonapi.Relationship")
private data class RelationshipWire(
    val data: JsonElement? = null,
    val links: JsonObject? = null,
    val meta: JsonObject? = null,
)

private object RelationshipSerializer : KSerializer<Relationship> {
    private val wire = RelationshipWire.serializer()
    override val descriptor: SerialDescriptor = wire.descriptor

    override fun serialize(encoder: Encoder, value: Relationship) {
        encoder.encodeSerializableValue(wire, RelationshipWire(value.data, value.links, value.meta))
    }

    override fun deserialize(decoder: Decoder): Relationship {
        val (value, explicitNull) = decoder.decodeWire(wire)
        return Relationship(if (explicitNull) JsonNull else value.data, value.links, value.meta)
    }
}

// Generated nullable serializers collapse an explicit null and an omitted member.
private fun <T> Decoder.decodeWire(serializer: KSerializer<T>): Pair<T, Boolean> =
    if (this is JsonDecoder) {
        val element = decodeJsonElement()
        val data = (element as? JsonObject)?.get("data")
        json.decodeFromJsonElement(serializer, element) to (data === JsonNull)
    } else {
        decodeSerializableValue(serializer) to false
    }
