package com.example.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.ElectricalServices
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Functions
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.Timeline
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material.icons.outlined.Waves
import androidx.compose.material.icons.outlined.Whatshot
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.designsystem.LabBranchId
import com.example.ui.designsystem.LabSectionHeader
import com.example.ui.designsystem.LabStatusBadge
import com.example.ui.designsystem.LabStatusKind
import com.example.ui.designsystem.LabSurface
import com.example.ui.designsystem.LabSurfaceTone
import com.example.ui.designsystem.LabTokens
import com.example.ui.navigation.FieldLabRoute

private data class HomeModuleSpec(
  val route: FieldLabRoute,
  val branchId: LabBranchId,
  val icon: ImageVector,
  val titleRes: Int,
  val descriptionRes: Int,
  val topicsRes: Int,
  val testTag: String,
  val contentDescriptionRes: Int,
  val syllabusRoute: FieldLabRoute.Curriculum,
  val syllabusCodeLabel: String,
  val syllabusTestTag: String,
)

private val HOME_MODULES = listOf(
  HomeModuleSpec(
    route = FieldLabRoute.Electromagnetism,
    branchId = LabBranchId.ELECTROMAGNETISM,
    icon = Icons.Outlined.Bolt,
    titleRes = R.string.home_mod_em_title,
    descriptionRes = R.string.home_mod_em_desc,
    topicsRes = R.string.home_mod_em_topics,
    testTag = "home_card_electromagnetism",
    contentDescriptionRes = R.string.cd_home_open_electromagnetism,
    syllabusRoute = FieldLabRoute.Curriculum(branchCode = "EM"),
    syllabusCodeLabel = "EM",
    syllabusTestTag = "home_syllabus_link_em",
  ),
  HomeModuleSpec(
    route = FieldLabRoute.Oscillations,
    branchId = LabBranchId.OSCILLATIONS_WAVES,
    icon = Icons.Outlined.Waves,
    titleRes = R.string.home_mod_osc_title,
    descriptionRes = R.string.home_mod_osc_desc,
    topicsRes = R.string.home_mod_osc_topics,
    testTag = "home_card_oscillations",
    contentDescriptionRes = R.string.cd_home_open_oscillations,
    syllabusRoute = FieldLabRoute.Curriculum(branchCode = "W"),
    syllabusCodeLabel = "W",
    syllabusTestTag = "home_syllabus_link_osc",
  ),
  HomeModuleSpec(
    route = FieldLabRoute.Acoustics,
    branchId = LabBranchId.ACOUSTICS,
    icon = Icons.Outlined.GraphicEq,
    titleRes = R.string.home_mod_acoustics_title,
    descriptionRes = R.string.home_mod_acoustics_desc,
    topicsRes = R.string.home_mod_acoustics_topics,
    testTag = "home_card_acoustics",
    contentDescriptionRes = R.string.cd_home_open_acoustics,
    syllabusRoute = FieldLabRoute.Curriculum(branchCode = "W", groupCode = "W-D"),
    syllabusCodeLabel = "W-D",
    syllabusTestTag = "home_syllabus_link_acoustics",
  ),
  HomeModuleSpec(
    route = FieldLabRoute.Optics,
    branchId = LabBranchId.OPTICS,
    icon = Icons.Outlined.Visibility,
    titleRes = R.string.home_mod_optics_title,
    descriptionRes = R.string.home_mod_optics_desc,
    topicsRes = R.string.home_mod_optics_topics,
    testTag = "home_card_optics",
    contentDescriptionRes = R.string.cd_home_open_optics,
    syllabusRoute = FieldLabRoute.Curriculum(branchCode = "O", groupCode = "O-A"),
    syllabusCodeLabel = "O-A",
    syllabusTestTag = "home_syllabus_link_optics",
  ),
  HomeModuleSpec(
    route = FieldLabRoute.Mechanics,
    branchId = LabBranchId.MECHANICS,
    icon = Icons.Outlined.Timeline,
    titleRes = R.string.home_mod_mechanics_title,
    descriptionRes = R.string.home_mod_mechanics_desc,
    topicsRes = R.string.home_mod_mechanics_topics,
    testTag = "home_card_mechanics",
    contentDescriptionRes = R.string.cd_home_open_mechanics,
    syllabusRoute = FieldLabRoute.Curriculum(branchCode = "M"),
    syllabusCodeLabel = "M",
    syllabusTestTag = "home_syllabus_link_mechanics",
  ),
  HomeModuleSpec(
    route = FieldLabRoute.Gravitation,
    branchId = LabBranchId.GRAVITATION,
    icon = Icons.Outlined.Public,
    titleRes = R.string.home_mod_gravitation_title,
    descriptionRes = R.string.home_mod_gravitation_desc,
    topicsRes = R.string.home_mod_gravitation_topics,
    testTag = "home_card_gravitation",
    contentDescriptionRes = R.string.cd_home_open_gravitation,
    syllabusRoute = FieldLabRoute.Curriculum(branchCode = "G", groupCode = "G-A"),
    syllabusCodeLabel = "G-A",
    syllabusTestTag = "home_syllabus_link_gravitation",
  ),
  HomeModuleSpec(
    route = FieldLabRoute.Fluids,
    branchId = LabBranchId.FLUIDS,
    icon = Icons.Outlined.WaterDrop,
    titleRes = R.string.home_mod_fluids_title,
    descriptionRes = R.string.home_mod_fluids_desc,
    topicsRes = R.string.home_mod_fluids_topics,
    testTag = "home_card_fluids",
    contentDescriptionRes = R.string.cd_home_open_fluids,
    syllabusRoute = FieldLabRoute.Curriculum(branchCode = "F", groupCode = "F-A"),
    syllabusCodeLabel = "F-A",
    syllabusTestTag = "home_syllabus_link_fluids",
  ),
  HomeModuleSpec(
    route = FieldLabRoute.Electrostatics,
    branchId = LabBranchId.ELECTROMAGNETISM,
    icon = Icons.Outlined.Bolt,
    titleRes = R.string.home_mod_electrostatics_title,
    descriptionRes = R.string.home_mod_electrostatics_desc,
    topicsRes = R.string.home_mod_electrostatics_topics,
    testTag = "home_card_electrostatics",
    contentDescriptionRes = R.string.cd_home_open_electrostatics,
    syllabusRoute = FieldLabRoute.Curriculum(branchCode = "E", groupCode = "E-A"),
    syllabusCodeLabel = "E-A",
    syllabusTestTag = "home_syllabus_link_electrostatics",
  ),
  HomeModuleSpec(
    route = FieldLabRoute.CurrentElectricity,
    branchId = LabBranchId.CIRCUITS,
    icon = Icons.Outlined.ElectricalServices,
    titleRes = R.string.home_mod_current_title,
    descriptionRes = R.string.home_mod_current_desc,
    topicsRes = R.string.home_mod_current_topics,
    testTag = "home_card_current",
    contentDescriptionRes = R.string.cd_home_open_current,
    syllabusRoute = FieldLabRoute.Curriculum(branchCode = "C", groupCode = "C-A"),
    syllabusCodeLabel = "C-A",
    syllabusTestTag = "home_syllabus_link_current",
  ),
  HomeModuleSpec(
    route = FieldLabRoute.Electronics,
    branchId = LabBranchId.CIRCUITS,
    icon = Icons.Outlined.Memory,
    titleRes = R.string.home_mod_electronics_title,
    descriptionRes = R.string.home_mod_electronics_desc,
    topicsRes = R.string.home_mod_electronics_topics,
    testTag = "home_card_electronics",
    contentDescriptionRes = R.string.cd_home_open_electronics,
    syllabusRoute = FieldLabRoute.Curriculum(branchCode = "C", groupCode = "C-E"),
    syllabusCodeLabel = "C-E",
    syllabusTestTag = "home_syllabus_link_electronics",
  ),
  HomeModuleSpec(
    route = FieldLabRoute.Magnetism,
    branchId = LabBranchId.ELECTROMAGNETISM,
    icon = Icons.Outlined.Explore,
    titleRes = R.string.home_mod_magnetism_title,
    descriptionRes = R.string.home_mod_magnetism_desc,
    topicsRes = R.string.home_mod_magnetism_topics,
    testTag = "home_card_magnetism",
    contentDescriptionRes = R.string.cd_home_open_magnetism,
    syllabusRoute = FieldLabRoute.Curriculum(branchCode = "EM", groupCode = "EM-A"),
    syllabusCodeLabel = "EM-A",
    syllabusTestTag = "home_syllabus_link_magnetism",
  ),
  HomeModuleSpec(
    route = FieldLabRoute.Thermal,
    branchId = LabBranchId.THERMODYNAMICS,
    icon = Icons.Outlined.Whatshot,
    titleRes = R.string.home_mod_thermal_title,
    descriptionRes = R.string.home_mod_thermal_desc,
    topicsRes = R.string.home_mod_thermal_topics,
    testTag = "home_card_thermal",
    contentDescriptionRes = R.string.cd_home_open_thermal,
    syllabusRoute = FieldLabRoute.Curriculum(branchCode = "T", groupCode = "T-A"),
    syllabusCodeLabel = "T-A",
    syllabusTestTag = "home_syllabus_link_thermal",
  ),
  HomeModuleSpec(
    route = FieldLabRoute.MathFoundations,
    branchId = LabBranchId.MATH_FOUNDATIONS,
    icon = Icons.Outlined.Functions,
    titleRes = R.string.home_mod_mf_title,
    descriptionRes = R.string.home_mod_mf_desc,
    topicsRes = R.string.home_mod_mf_topics,
    testTag = "home_card_mf",
    contentDescriptionRes = R.string.cd_home_open_mf,
    syllabusRoute = FieldLabRoute.Curriculum(branchCode = "MF", groupCode = "MF-A"),
    syllabusCodeLabel = "MF-A",
    syllabusTestTag = "home_syllabus_link_mf",
  ),
)

/**
 * Precision Bench Home Dashboard serving as the main entry point to FieldLab's physics modules.
 * Displays real available workbenches with semantic branch accents and concise scientific copy.
 */
@Composable
fun HomeDashboardScreen(
  onOpenRoute: (FieldLabRoute) -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val scrollState = rememberScrollState()

  BoxWithConstraints(
    modifier = modifier
      .fillMaxSize()
      .background(colors.canvasBg)
      .testTag("home_dashboard_screen"),
  ) {
    val isWide = maxWidth >= 720.dp
    val isMediumOrWide = maxWidth >= 600.dp
    val horizontalGutter = if (isMediumOrWide) spacing.screenGutterExpanded else spacing.screenGutterCompact

    Column(
      modifier = Modifier
        .fillMaxSize()
        .verticalScroll(scrollState)
        .padding(
          horizontal = horizontalGutter,
          vertical = if (isWide) spacing.sm else spacing.md,
        ),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 960.dp),
        verticalArrangement = Arrangement.spacedBy(if (isWide) spacing.sm else spacing.lg),
      ) {
        HomeMasthead()

        HomeWelcomeBlock()

        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
          LabSectionHeader(
            title = stringResource(R.string.home_section_modules),
            subtitle = stringResource(R.string.home_section_modules_subtitle),
            testTag = "home_modules_header",
          )

          if (isWide) {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
              HOME_MODULES.chunked(2).forEach { rowSpecs ->
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                  verticalAlignment = Alignment.Top,
                ) {
                  rowSpecs.forEach { spec ->
                    Column(
                      modifier = Modifier.weight(1f),
                      verticalArrangement = Arrangement.spacedBy(spacing.xxs),
                    ) {
                      HomeModuleCard(
                        spec = spec,
                        onClick = { onOpenRoute(spec.route) },
                        modifier = Modifier.fillMaxWidth(),
                      )
                      HomeSyllabusShortcut(
                        spec = spec,
                        onClick = { onOpenRoute(spec.syllabusRoute) },
                      )
                    }
                  }
                  if (rowSpecs.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                  }
                }
              }
            }
          } else {
            Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
              HOME_MODULES.forEach { spec ->
                Column(verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
                  HomeModuleCard(
                    spec = spec,
                    onClick = { onOpenRoute(spec.route) },
                    modifier = Modifier.fillMaxWidth(),
                  )
                  HomeSyllabusShortcut(
                    spec = spec,
                    onClick = { onOpenRoute(spec.syllabusRoute) },
                  )
                }
              }
            }
          }
        }

        HomeCurriculumSection(
          isWide = isWide,
          onOpenCurriculum = { onOpenRoute(FieldLabRoute.Curriculum()) },
        )

        HomeApproachSection(isWide = isWide)

        Spacer(modifier = Modifier.height(spacing.xs))
      }
    }
  }
}

@Composable
private fun HomeMasthead() {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val emAccent = colors.branches.accentFor(LabBranchId.ELECTROMAGNETISM)

  Row(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("home_masthead"),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(spacing.sm),
      modifier = Modifier.weight(1f),
    ) {
      Box(
        modifier = Modifier
          .size(40.dp)
          .clip(RoundedCornerShape(12.dp))
          .background(colors.branches.containerFor(emAccent)),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = Icons.Outlined.Science,
          contentDescription = null,
          tint = emAccent,
          modifier = Modifier.size(22.dp),
        )
      }
      Column {
        Text(
          text = stringResource(R.string.home_brand_wordmark),
          style = LabTokens.typography.screenTitle.copy(letterSpacing = 1.2.sp),
          color = colors.textPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = stringResource(R.string.home_brand_tagline),
          style = LabTokens.typography.microLabel,
          color = colors.textMuted,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }

    Spacer(modifier = Modifier.width(spacing.xs))

    LabStatusBadge(
      label = stringResource(R.string.home_badge_offline),
      kind = LabStatusKind.INFO,
      accentOverride = emAccent,
      contentDescription = stringResource(R.string.cd_home_offline_badge),
      testTag = "home_offline_badge",
    )
  }
}

@Composable
private fun HomeWelcomeBlock() {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val emAccent = colors.branches.accentFor(LabBranchId.ELECTROMAGNETISM)

  Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(spacing.xs),
  ) {
    Text(
      text = stringResource(R.string.home_hero_title),
      style = LabTokens.typography.displayTitle,
      color = colors.textPrimary,
      modifier = Modifier.semantics { heading() },
    )
    Text(
      text = stringResource(R.string.home_hero_subtitle),
      style = LabTokens.typography.body,
      color = colors.textSecondary,
    )
    Spacer(modifier = Modifier.height(spacing.xxs))
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(
        modifier = Modifier
          .width(44.dp)
          .height(2.dp)
          .clip(CircleShape)
          .background(emAccent),
      )
      HorizontalDivider(
        modifier = Modifier.weight(1f),
        thickness = LabTokens.shapes.dividerThickness,
        color = colors.divider,
      )
    }
  }
}

@Composable
private fun HomeModuleCard(
  spec: HomeModuleSpec,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(spec.branchId)
  val accentContainer = colors.branches.containerFor(accent)

  LabSurface(
    modifier = modifier,
    tone = LabSurfaceTone.BASE,
    shape = LabTokens.shapes.card,
    borderColor = colors.borderSubtle,
    contentPadding = PaddingValues(0.dp),
    onClick = onClick,
    testTag = spec.testTag,
    contentDescription = stringResource(spec.contentDescriptionRes),
  ) {
    // Subtle instrument accent strip along the top edge.
    Box(
      modifier = Modifier
        .fillMaxWidth()
        .height(3.dp)
        .background(accent),
    )

    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(spacing.cardPadding),
      verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Box(
          modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(accentContainer),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = spec.icon,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(22.dp),
          )
        }

        LabStatusBadge(
          label = stringResource(R.string.home_badge_ready),
          kind = LabStatusKind.READY,
        )
      }

      Column(verticalArrangement = Arrangement.spacedBy(spacing.xxs)) {
        Text(
          text = stringResource(spec.titleRes),
          style = LabTokens.typography.cardTitle.copy(fontSize = 16.sp, lineHeight = 22.sp),
          color = colors.textPrimary,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = stringResource(spec.descriptionRes),
          style = LabTokens.typography.bodySecondary,
          color = colors.textSecondary,
        )
      }

      Text(
        text = stringResource(spec.topicsRes),
        style = LabTokens.typography.microLabel,
        color = accent,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )

      HorizontalDivider(
        thickness = LabTokens.shapes.dividerThickness,
        color = colors.divider,
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = stringResource(R.string.home_action_open_workbench),
          style = LabTokens.typography.label.copy(fontWeight = FontWeight.SemiBold),
          color = colors.textPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        Spacer(modifier = Modifier.width(spacing.xs))
        Icon(
          imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
          contentDescription = null,
          tint = accent,
          modifier = Modifier.size(18.dp),
        )
      }
    }
  }
}

@Composable
private fun HomeSyllabusShortcut(
  spec: HomeModuleSpec,
  onClick: () -> Unit,
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(spec.branchId)
  val branchName = stringResource(spec.titleRes)
  val shortcutCd = stringResource(R.string.cd_home_open_branch_syllabus, branchName)

  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.End,
  ) {
    TextButton(
      onClick = onClick,
      contentPadding = PaddingValues(horizontal = spacing.xs, vertical = 0.dp),
      modifier = Modifier
        .semantics { contentDescription = shortcutCd }
        .testTag(spec.syllabusTestTag),
    ) {
      Icon(
        imageVector = Icons.AutoMirrored.Outlined.MenuBook,
        contentDescription = null,
        tint = accent,
        modifier = Modifier.size(16.dp),
      )
      Spacer(modifier = Modifier.width(spacing.xxs))
      Text(
        text = stringResource(R.string.home_action_view_syllabus_branch, spec.syllabusCodeLabel),
        style = LabTokens.typography.microLabel,
        color = colors.textSecondary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun HomeCurriculumSection(
  isWide: Boolean,
  onOpenCurriculum: () -> Unit,
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing
  val accent = colors.branches.accentFor(LabBranchId.MATH_FOUNDATIONS)
  val accentContainer = colors.branches.containerFor(accent)

  Column(verticalArrangement = Arrangement.spacedBy(if (isWide) spacing.xs else spacing.sm)) {
    if (!isWide) {
      LabSectionHeader(
        title = stringResource(R.string.home_section_curriculum),
        subtitle = stringResource(R.string.home_section_curriculum_subtitle),
        testTag = "home_curriculum_header",
      )
    }

    LabSurface(
      modifier = Modifier.fillMaxWidth(),
      tone = LabSurfaceTone.BASE,
      shape = LabTokens.shapes.card,
      borderColor = colors.borderSubtle,
      contentPadding = PaddingValues(if (isWide) spacing.cardPaddingCompact else spacing.cardPadding),
      onClick = onOpenCurriculum,
      testTag = "home_card_curriculum",
      contentDescription = stringResource(R.string.cd_home_open_curriculum),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
      ) {
        Box(
          modifier = Modifier
            .size(if (isWide) 38.dp else 44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(accentContainer),
          contentAlignment = Alignment.Center,
        ) {
          Icon(
            imageVector = Icons.AutoMirrored.Outlined.MenuBook,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(if (isWide) 20.dp else 22.dp),
          )
        }

        Column(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(if (isWide) 2.dp else spacing.xxs),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = stringResource(R.string.home_curriculum_title),
              style = LabTokens.typography.cardTitle,
              color = colors.textPrimary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            LabStatusBadge(
              label = stringResource(R.string.home_badge_offline),
              kind = LabStatusKind.INFO,
              accentOverride = accent,
              showDot = false,
            )
          }
          Text(
            text = stringResource(R.string.home_curriculum_desc),
            style = LabTokens.typography.bodySecondary,
            color = colors.textSecondary,
            maxLines = if (isWide) 1 else 3,
            overflow = TextOverflow.Ellipsis,
          )
          if (!isWide) {
            Text(
              text = stringResource(R.string.home_curriculum_meta),
              style = LabTokens.typography.microLabel,
              color = accent,
            )
          }
        }

        if (isWide) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
          ) {
            Text(
              text = stringResource(R.string.home_action_browse_curriculum),
              style = LabTokens.typography.label.copy(fontWeight = FontWeight.SemiBold),
              color = colors.textPrimary,
            )
            Icon(
              imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
              contentDescription = null,
              tint = accent,
              modifier = Modifier.size(18.dp),
            )
          }
        }
      }

      if (!isWide) {
        Spacer(modifier = Modifier.height(spacing.sm))
        HorizontalDivider(color = colors.divider, thickness = LabTokens.shapes.dividerThickness)
        Spacer(modifier = Modifier.height(spacing.xs))

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.home_action_browse_curriculum),
            style = LabTokens.typography.label.copy(fontWeight = FontWeight.SemiBold),
            color = colors.textPrimary,
          )
          Icon(
            imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(18.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun HomeApproachSection(isWide: Boolean) {
  val spacing = LabTokens.spacing
  val colors = LabTokens.colors

  Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
    LabSectionHeader(
      title = stringResource(R.string.home_section_approach),
      testTag = "home_approach_header",
    )

    LabSurface(
      tone = LabSurfaceTone.CONTAINER,
      shape = LabTokens.shapes.card,
      borderColor = colors.borderSubtle,
      contentPadding = PaddingValues(spacing.cardPadding),
      testTag = "home_approach_card",
    ) {
      if (isWide) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
          ApproachPrinciple(
            title = stringResource(R.string.home_principle_deterministic_title),
            body = stringResource(R.string.home_principle_deterministic_desc),
            accent = colors.branches.accentFor(LabBranchId.ELECTROMAGNETISM),
            modifier = Modifier.weight(1f),
          )
          ApproachPrinciple(
            title = stringResource(R.string.home_principle_interactive_title),
            body = stringResource(R.string.home_principle_interactive_desc),
            accent = colors.branches.accentFor(LabBranchId.OSCILLATIONS_WAVES),
            modifier = Modifier.weight(1f),
          )
          ApproachPrinciple(
            title = stringResource(R.string.home_principle_offline_title),
            body = stringResource(R.string.home_principle_offline_desc),
            accent = colors.branches.accentFor(LabBranchId.ACOUSTICS),
            modifier = Modifier.weight(1f),
          )
        }
      } else {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
          ApproachPrinciple(
            title = stringResource(R.string.home_principle_deterministic_title),
            body = stringResource(R.string.home_principle_deterministic_desc),
            accent = colors.branches.accentFor(LabBranchId.ELECTROMAGNETISM),
          )
          HorizontalDivider(color = colors.divider, thickness = LabTokens.shapes.dividerThickness)
          ApproachPrinciple(
            title = stringResource(R.string.home_principle_interactive_title),
            body = stringResource(R.string.home_principle_interactive_desc),
            accent = colors.branches.accentFor(LabBranchId.OSCILLATIONS_WAVES),
          )
          HorizontalDivider(color = colors.divider, thickness = LabTokens.shapes.dividerThickness)
          ApproachPrinciple(
            title = stringResource(R.string.home_principle_offline_title),
            body = stringResource(R.string.home_principle_offline_desc),
            accent = colors.branches.accentFor(LabBranchId.ACOUSTICS),
          )
        }
      }
    }
  }
}

@Composable
private fun ApproachPrinciple(
  title: String,
  body: String,
  accent: Color,
  modifier: Modifier = Modifier,
) {
  val colors = LabTokens.colors
  val spacing = LabTokens.spacing

  Column(
    modifier = modifier,
    verticalArrangement = Arrangement.spacedBy(spacing.xxs),
  ) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
      Box(
        modifier = Modifier
          .size(6.dp)
          .clip(CircleShape)
          .background(accent),
      )
      Text(
        text = title,
        style = LabTokens.typography.microLabel,
        color = colors.textPrimary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    Text(
      text = body,
      style = LabTokens.typography.bodySecondary,
      color = colors.textSecondary,
    )
  }
}
