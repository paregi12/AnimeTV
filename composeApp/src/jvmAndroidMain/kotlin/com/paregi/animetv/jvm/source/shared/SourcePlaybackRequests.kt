package com.paregi.animetv.jvm.source.shared

import com.paregi.animetv.jvm.source.CatalogSource
import org.json.JSONObject

typealias SourceRequestText = suspend (
    url: String,
    body: String?,
    contentType: String?,
    accept: String,
    source: CatalogSource,
    referer: String,
    origin: String?
) -> String

typealias SourceRequestTextWithUrl = suspend (
    url: String,
    body: String?,
    contentType: String?,
    accept: String,
    source: CatalogSource,
    referer: String,
    origin: String?
) -> Pair<String, String>

typealias SourceRequestJson = suspend (
    url: String,
    body: String?,
    referer: String,
    origin: String?,
    source: CatalogSource?
) -> JSONObject
