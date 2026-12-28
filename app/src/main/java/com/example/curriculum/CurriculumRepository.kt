package com.example.curriculum

import android.content.Context
import java.io.InputStream
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/**
 * Offline loader and in-memory search index for the bundled `fieldlab-curriculum-v1.json` manifest.
 *
 * Uses Android's built-in `org.json` parser with zero external dependencies and caches the parsed
 * manifest and normalized search entries so UI filtering never re-parses JSON.
 */
object CurriculumRepository {
  const val MANIFEST_ASSET_NAME: String = "fieldlab-curriculum-v1.json"

  @Volatile
  private var cachedManifest: CurriculumManifest? = null

  @Volatile
  private var cachedSearchIndex: List<IndexedSearchEntry>? = null

  /** Loads and caches the bundled manifest from Android assets on first call. */
  fun loadFromAssets(context: Context): CurriculumManifest {
    cachedManifest?.let { return it }
    return synchronized(this) {
      cachedManifest?.let { return@synchronized it }
      val jsonText = context.applicationContext.assets.open(MANIFEST_ASSET_NAME).use { stream ->
        stream.bufferedReader(Charsets.UTF_8).readText()
      }
      val parsed = parseManifest(jsonText)
      cachedManifest = parsed
      cachedSearchIndex = buildSearchIndex(parsed)
      parsed
    }
  }

  /** Parses a manifest directly from an [InputStream] (useful for JVM tests). */
  fun parseFromStream(inputStream: InputStream): CurriculumManifest {
    val jsonText = inputStream.bufferedReader(Charsets.UTF_8).readText()
    return parseManifest(jsonText)
  }

  /** Parses raw manifest JSON verbatim without modifying source ordering or counts. */
  fun parseManifest(jsonText: String): CurriculumManifest {
    val root = JSONObject(jsonText)
    val summaryObj = root.getJSONObject("summary")
    val summary = CurriculumSummary(
      branchCount = summaryObj.getInt("branches"),
      groupCount = summaryObj.getInt("groups"),
      declaredConceptCount = summaryObj.getInt("declaredConcepts"),
      enumeratedConceptCount = summaryObj.getInt("enumeratedConcepts"),
      groupedDescriptionDeclaredConceptCount =
        summaryObj.getInt("groupedDescriptionDeclaredConcepts"),
      part6ListedIdPositionCount = summaryObj.getInt("part6ListedIdPositions"),
      listedIdPositionTotal = summaryObj.getInt("listedIdPositionsTotal"),
      sumOfGroupHeaderDeclaredCounts = summaryObj.getInt("sumOfGroupHeaderDeclaredCounts"),
      priorityGroupCount = summaryObj.getInt("priorityGroups"),
      includedNonPriorityGroupCount = summaryObj.getInt("includedNonPriorityGroups"),
      postponedGroupCount = summaryObj.getInt("postponedGroups"),
      excludedConceptCount = summaryObj.getInt("excludedConcepts"),
    )

    val issues = parseDataQualityIssues(root.optJSONArray("dataQualityIssues"))
    val branchesArray = root.getJSONArray("branches")
    val branches = ArrayList<CurriculumBranch>(branchesArray.length())

    var totalReady = 0
    var totalPlannedEnumerated = 0

    for (bi in 0 until branchesArray.length()) {
      val bObj = branchesArray.getJSONObject(bi)
      val branchCode = bObj.getString("code")
      val groupsArray = bObj.getJSONArray("groups")
      val groups = ArrayList<CurriculumGroup>(groupsArray.length())
      var branchReady = 0

      for (gi in 0 until groupsArray.length()) {
        val gObj = groupsArray.getJSONObject(gi)
        val groupCode = gObj.getString("code")
        val conceptsArray = gObj.optJSONArray("concepts") ?: JSONArray()
        val concepts = ArrayList<CurriculumConcept>(conceptsArray.length())
        var groupReady = 0

        for (ci in 0 until conceptsArray.length()) {
          val cObj = conceptsArray.getJSONObject(ci)
          val conceptId = cObj.getString("id")
          val mapping = CurriculumImplementationRegistry.mappingFor(conceptId)
          val status = mapping?.status ?: CurriculumImplementationStatus.PLANNED
          if (status == CurriculumImplementationStatus.READY) {
            groupReady++
            totalReady++
          } else {
            totalPlannedEnumerated++
          }
          concepts.add(
            CurriculumConcept(
              id = conceptId,
              name = cObj.getString("name"),
              branchCode = branchCode,
              groupCode = groupCode,
              orderIndex = ci,
              status = status,
              mapping = mapping,
            ),
          )
        }

        val groupedArray = gObj.optJSONArray("groupedDescriptions") ?: JSONArray()
        val groupedDescriptions = ArrayList<CurriculumGroupedDescription>(groupedArray.length())
        for (di in 0 until groupedArray.length()) {
          val dObj = groupedArray.getJSONObject(di)
          groupedDescriptions.add(
            CurriculumGroupedDescription(
              idRange = dObj.getString("idRange"),
              description = dObj.getString("description"),
              branchCode = branchCode,
              groupCode = groupCode,
              orderIndex = di,
            ),
          )
        }

        groups.add(
          CurriculumGroup(
            code = groupCode,
            branchCode = branchCode,
            title = gObj.getString("title"),
            idRange = gObj.getString("idRange"),
            declaredConceptCount = gObj.getInt("declaredConceptCount"),
            enumeratedConceptCount = gObj.getInt("enumeratedConceptCount"),
            listedIdPositionCount = gObj.getInt("listedIdPositionCount"),
            enumerationStatus = gObj.getString("enumerationStatus"),
            inclusionStatus = gObj.getString("inclusionStatus"),
            isPriority = gObj.getBoolean("isPriority"),
            priorityStatus = gObj.getString("priorityStatus"),
            postponementStatus = gObj.getString("postponementStatus"),
            postponementNote = gObj.nullableString("postponementNote"),
            concepts = concepts,
            groupedDescriptions = groupedDescriptions,
            sourceNotes = gObj.optJSONArray("sourceNotes").toStringList(),
            dataQualityIssueIds = gObj.optJSONArray("dataQualityIssues").toStringList(),
            readyCount = groupReady,
          ),
        )
        branchReady += groupReady
      }

      branches.add(
        CurriculumBranch(
          code = branchCode,
          name = bObj.getString("name"),
          sectionHeadingName = bObj.nullableString("sectionHeadingName"),
          part = bObj.getInt("part"),
          declaredConceptCount = bObj.getInt("declaredConceptCount"),
          enumeratedConceptCount = bObj.getInt("enumeratedConceptCount"),
          listedIdPositionCount = bObj.getInt("listedIdPositionCount"),
          sumOfGroupHeaderDeclaredCounts = bObj.getInt("sumOfGroupHeaderDeclaredCounts"),
          groupCount = bObj.getInt("groupCount"),
          priorityGroupCount = bObj.getInt("priorityGroupCount"),
          groups = groups,
          readyCount = branchReady,
        ),
      )
    }

    return CurriculumManifest(
      schemaVersion = root.getString("schemaVersion"),
      curriculumVersion = root.getString("curriculumVersion"),
      referenceEdition = root.getString("referenceEdition"),
      title = root.getString("title"),
      implementationStatusDisclaimer = root.getString("implementationStatusDisclaimer"),
      summary = summary,
      branches = branches,
      dataQualityIssues = issues,
      totalReadyCount = totalReady,
      totalPlannedEnumeratedCount = totalPlannedEnumerated,
    )
  }

  /** Creates a standalone search index for [manifest] (cached automatically by [loadFromAssets]). */
  fun createSearchIndex(manifest: CurriculumManifest): CurriculumSearchIndex =
    CurriculumSearchIndex(buildSearchIndex(manifest))

  /** Fast offline search against the cached index loaded via [loadFromAssets]. */
  fun searchCached(
    manifest: CurriculumManifest,
    query: String,
    filter: CurriculumSearchFilter = CurriculumSearchFilter.ALL,
    branchCodeFilter: String? = null,
  ): List<CurriculumSearchResult> {
    val index = cachedSearchIndex ?: buildSearchIndex(manifest).also { cachedSearchIndex = it }
    return runSearch(index, query, filter, branchCodeFilter)
  }

  private fun parseDataQualityIssues(array: JSONArray?): List<CurriculumDataQualityIssue> {
    if (array == null) return emptyList()
    val result = ArrayList<CurriculumDataQualityIssue>(array.length())
    for (i in 0 until array.length()) {
      val obj = array.getJSONObject(i)
      result.add(
        CurriculumDataQualityIssue(
          id = obj.getString("id"),
          category = obj.getString("category"),
          severity = obj.getString("severity"),
          branchCode = obj.getString("branchCode"),
          status = obj.getString("status"),
          summary = obj.getString("summary"),
          details = obj.getString("details"),
          affectedGroups = obj.optJSONArray("affectedGroups").toStringList(),
        ),
      )
    }
    return result
  }

  private fun buildSearchIndex(manifest: CurriculumManifest): List<IndexedSearchEntry> {
    val entries = ArrayList<IndexedSearchEntry>(1300)
    manifest.branches.forEach { branch ->
      val branchHaystack = normalize("${branch.code} ${branch.name} ${branch.sectionHeadingName.orEmpty()}")
      branch.groups.forEach { group ->
        val groupHaystack = normalize("${group.code} ${group.title} ${group.idRange} $branchHaystack")
        entries.add(
          IndexedSearchEntry(
            result = CurriculumSearchResult.GroupHit(
              group = group,
              branchName = branch.name,
              matchContext = "${branch.code} · ${group.idRange}",
            ),
            primaryText = normalize("${group.code} ${group.title}"),
            fullHaystack = groupHaystack,
            status = if (group.readyCount > 0) {
              CurriculumImplementationStatus.READY
            } else {
              CurriculumImplementationStatus.PLANNED
            },
            isGroupLevel = true,
            branchCode = branch.code,
          ),
        )

        group.concepts.forEach { concept ->
          val mappingKeywords = concept.mapping?.let {
            "${it.workbenchLabel} ${it.implementationLabel} ${it.engineName} ${it.notes}"
          }.orEmpty()
          val conceptPrimary = normalize("${concept.id} ${concept.name}")
          entries.add(
            IndexedSearchEntry(
              result = CurriculumSearchResult.ConceptHit(
                concept = concept,
                groupTitle = group.title,
                branchName = branch.name,
                matchContext = "${branch.code} · ${group.code} · ${group.title}",
              ),
              primaryText = conceptPrimary,
              fullHaystack = normalize("$conceptPrimary $groupHaystack $mappingKeywords"),
              status = concept.status,
              isGroupLevel = false,
              branchCode = branch.code,
            ),
          )
        }

        group.groupedDescriptions.forEach { outline ->
          val outlinePrimary = normalize("${outline.idRange} ${outline.description}")
          entries.add(
            IndexedSearchEntry(
              result = CurriculumSearchResult.GroupedOutlineHit(
                entry = outline,
                groupTitle = group.title,
                branchName = branch.name,
                matchContext = "${branch.code} · ${group.code} · ${group.title}",
              ),
              primaryText = outlinePrimary,
              fullHaystack = normalize("$outlinePrimary $groupHaystack"),
              status = CurriculumImplementationStatus.PLANNED,
              isGroupLevel = false,
              branchCode = branch.code,
            ),
          )
        }
      }
    }
    return entries
  }

  private fun runSearch(
    entries: List<IndexedSearchEntry>,
    query: String,
    filter: CurriculumSearchFilter,
    branchCodeFilter: String?,
  ): List<CurriculumSearchResult> {
    val normalizedQuery = normalize(query)
    val tokens = normalizedQuery.split(' ').filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return emptyList()

    val exactIdMatches = ArrayList<CurriculumSearchResult>()
    val primaryMatches = ArrayList<CurriculumSearchResult>()
    val secondaryMatches = ArrayList<CurriculumSearchResult>()

    for (entry in entries) {
      if (branchCodeFilter != null && entry.branchCode != branchCodeFilter) continue
      when (filter) {
        CurriculumSearchFilter.ALL -> Unit
        CurriculumSearchFilter.READY -> {
          if (entry.status != CurriculumImplementationStatus.READY) continue
          if (entry.isGroupLevel) continue
        }
        CurriculumSearchFilter.PLANNED -> {
          if (entry.status != CurriculumImplementationStatus.PLANNED) continue
        }
      }

      if (!tokens.all { token -> entry.fullHaystack.contains(token) }) continue

      val exactIdMatch = when (val r = entry.result) {
        is CurriculumSearchResult.ConceptHit -> normalize(r.concept.id) == normalizedQuery
        is CurriculumSearchResult.GroupHit -> normalize(r.group.code) == normalizedQuery
        is CurriculumSearchResult.GroupedOutlineHit ->
          normalize(r.entry.idRange) == normalizedQuery
      }

      when {
        exactIdMatch -> exactIdMatches.add(entry.result)
        tokens.all { token -> entry.primaryText.contains(token) } -> primaryMatches.add(entry.result)
        else -> secondaryMatches.add(entry.result)
      }
    }

    return ArrayList<CurriculumSearchResult>(
      exactIdMatches.size + primaryMatches.size + secondaryMatches.size,
    ).apply {
      addAll(exactIdMatches)
      addAll(primaryMatches)
      addAll(secondaryMatches)
    }
  }

  internal fun normalize(raw: String): String =
    raw.lowercase(Locale.ROOT)
      .replace('–', '-')
      .replace('—', '-')
      .replace(WHITESPACE_REGEX, " ")
      .trim()

  private val WHITESPACE_REGEX = Regex("\\s+")

  private fun JSONObject.nullableString(key: String): String? {
    if (!has(key) || isNull(key)) return null
    return optString(key).takeIf { it.isNotEmpty() }
  }

  private fun JSONArray?.toStringList(): List<String> {
    if (this == null || length() == 0) return emptyList()
    return List(length()) { index -> getString(index) }
  }

  /** Reusable search index instance for deterministic JVM tests and UI callers. */
  class CurriculumSearchIndex internal constructor(
    private val entries: List<IndexedSearchEntry>,
  ) {
    fun search(
      query: String,
      filter: CurriculumSearchFilter = CurriculumSearchFilter.ALL,
      branchCodeFilter: String? = null,
    ): List<CurriculumSearchResult> = runSearch(entries, query, filter, branchCodeFilter)
  }

  internal data class IndexedSearchEntry(
    val result: CurriculumSearchResult,
    val primaryText: String,
    val fullHaystack: String,
    val status: CurriculumImplementationStatus,
    val isGroupLevel: Boolean,
    val branchCode: String,
  )
}
