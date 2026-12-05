// the module store's pieces: the account pill, section titles, the top pick card with its banner cut into grey, a module's card (with its banner when it has one), the updates row, the small pill, and the loading and message cards

package com.mochyy.mochymusic.ui.screens.settings.modules

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.mochyy.mochymusic.R
import com.mochyy.mochymusic.modules.browser.FeedModule
import com.mochyy.mochymusic.modules.browser.FeedPerson
import com.mochyy.mochymusic.ui.component.containerTransformSource
import com.mochyy.mochymusic.ui.theme.CircleShape
import com.mochyy.mochymusic.ui.theme.InterFontFamily
import com.mochyy.mochymusic.ui.theme.RoundedCornerShape
import com.mochyy.mochymusic.ui.theme.squarable

internal val BrowserCard = Color(0xFF292929)
internal val BrowserChipOn = Color(0xFF525252)
internal val BrowserSoft = Color.White.copy(alpha = 0.55f)
private val BrowserRaised = Color(0xFF3E3E3E)
private val BrowserBone = Color(0xFF4A4A4A)
private val BrowserPill = Color(0xFF5C5C5C)
private val BrowserPillQuiet = Color(0xFF3A3A3A)
private val BrowserOnline = Color(0xFF7CFF5A)

// every card in the store shares one small corner, and a module's page grows out of it with the same one
internal val CardRadius = 16.dp
private val CardShape by squarable { RoundedCornerShape(CardRadius) }
private val PillHeight = 20.dp

// a top pick's banner is nearly square; one in the list is half as tall as it's wide
private const val FeaturedBannerRatio = 1.04f
private const val ListBannerRatio = 2f

// the banner's foot turns into the card's grey over this short stretch instead of a long tinted melt
private val BannerCut = 30.dp
private val BannerCutBrush = Brush.verticalGradient(0f to Color.Transparent, 0.4f to BrowserCard.copy(alpha = 0.55f), 1f to BrowserCard)

/** the key a module's card and its store page share, so the page grows out of whichever card was tapped */
internal fun moduleTransitionKey(postId: String) = "module-$postId"

/** what a module's button says: it can be added, a newer one is out, it's already in, it's paid and not theirs yet, a web page to open, or a pack to look inside */
enum class BrowserAction { Add, Update, Added, Locked, Open, View }

/** the signed-in person's avatar, with a dot that's green while they're in mochy's bar */
@Composable
internal fun AccountChip(person: FeedPerson, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.height(44.dp).clip(RoundedCornerShape(22.dp)).background(BrowserCard).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val description = stringResource(R.string.module_browser_account, person.name)
        if (person.avatar != null) {
            AsyncImage(model = person.avatar, contentDescription = description, modifier = Modifier.size(30.dp).clip(CircleShape))
        } else {
            Box(Modifier.size(30.dp).clip(CircleShape).background(BrowserBone), contentAlignment = Alignment.Center) {
                Text(person.name.take(1).uppercase(), color = Color.White, fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
        }
        Box(Modifier.padding(horizontal = 10.dp).width(1.dp).height(20.dp).background(Color.White.copy(alpha = 0.35f)))
        Box(Modifier.padding(end = 4.dp).size(12.dp).clip(CircleShape).background(if (person.member) BrowserOnline else BrowserSoft))
    }
}

@Composable
internal fun BrowserSectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        color = Color.White,
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Black,
        fontSize = 30.sp,
        letterSpacing = (-0.8).sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

/** a top pick: its banner cut into the card's grey, then its icon, name, maker and get button */
@Composable
internal fun FeaturedCard(
    module: FeedModule,
    action: BrowserAction,
    fetching: Boolean,
    onOpen: (FeedModule) -> Unit,
    onAction: (FeedModule) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .containerTransformSource(moduleTransitionKey(module.id), cornerRadius = CardRadius, coverUrl = module.banner)
            .clip(CardShape)
            .background(BrowserCard)
            .clickable { onOpen(module) },
    ) {
        BannerArt(module.banner ?: module.icon, FeaturedBannerRatio)
        ModuleRow(
            module, action, fetching, onAction, getLabel = true, detail = false,
            modifier = Modifier.padding(start = 13.dp, end = 19.dp, top = 12.dp, bottom = 26.dp),
        )
    }
}

/** one module in the list: its banner on top when it has one, then its icon, name and maker; the card opens its store page, the pill adds it */
@Composable
internal fun BrowserModuleCard(
    module: FeedModule,
    action: BrowserAction,
    fetching: Boolean,
    onOpen: (FeedModule) -> Unit,
    onAction: (FeedModule) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .containerTransformSource(moduleTransitionKey(module.id), cornerRadius = CardRadius, coverUrl = module.banner)
            .clip(CardShape)
            .background(BrowserCard)
            .clickable { onOpen(module) },
    ) {
        module.banner?.let { BannerArt(it, ListBannerRatio) }
        ModuleRow(
            module, action, fetching, onAction, getLabel = false, detail = true,
            modifier = Modifier.padding(start = 13.dp, end = 18.dp, top = if (module.banner != null) 4.dp else 10.dp, bottom = 10.dp),
        )
    }
}

// the banner, its foot turned to the card's grey by one gradient drawn over it, no extra layer
@Composable
private fun BannerArt(picture: String?, ratio: Float) {
    Box(Modifier.fillMaxWidth().aspectRatio(ratio)) {
        AsyncImage(model = storeArtModel(picture), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(BannerCut).background(BannerCutBrush))
    }
}

// icon, name and who made it, with the version and size under it in the list, and the pill at the end
@Composable
private fun ModuleRow(module: FeedModule, action: BrowserAction, fetching: Boolean, onAction: (FeedModule) -> Unit, getLabel: Boolean, detail: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        ModuleLogo(module.moduleId ?: module.id, module.name, size = 49, art = module.icon, corner = 0.23f, fromStore = true)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(module.name, color = Color.White, fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp, letterSpacing = (-0.3).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            module.author?.let {
                Text(stringResource(R.string.module_browser_by, it), color = BrowserSoft, fontFamily = InterFontFamily, fontWeight = FontWeight.Medium, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (detail) {
                val facts = remember(module.version, module.size) {
                    listOfNotNull(module.version, module.size?.let { Formatter.formatShortFileSize(context, it) }).joinToString(" · ")
                }
                if (facts.isNotEmpty()) {
                    Text(facts, color = BrowserSoft, fontFamily = InterFontFamily, fontWeight = FontWeight.Medium, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Spacer(Modifier.width(6.dp))
        CardPill(action, fetching, getLabel) { onAction(module) }
    }
}

// the cards' small pill; it's drawn 20dp tall like the concept, but takes taps a little around it so it's still easy to hit
@Composable
private fun CardPill(action: BrowserAction, fetching: Boolean, getLabel: Boolean, onClick: () -> Unit) {
    val label = when (action) {
        BrowserAction.Add -> if (getLabel) R.string.module_browser_get else R.string.module_browser_add
        BrowserAction.Update -> R.string.module_browser_update
        BrowserAction.Added -> R.string.module_browser_added
        BrowserAction.Locked -> R.string.module_browser_locked
        BrowserAction.Open -> R.string.module_browser_open
        BrowserAction.View -> R.string.module_browser_view
    }
    // an update stands out in white; added and locked step back
    val (fill, ink) = when (action) {
        BrowserAction.Update -> Color.White to Color.Black
        BrowserAction.Added, BrowserAction.Locked -> BrowserPillQuiet to BrowserSoft
        else -> BrowserPill to Color.White.copy(alpha = 0.85f)
    }
    Box(
        Modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = !fetching && action != BrowserAction.Added, onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
    ) {
        Box(
            Modifier.height(PillHeight).widthIn(min = 49.dp).clip(RoundedCornerShape(PillHeight / 2)).background(fill).padding(horizontal = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (fetching) {
                CircularProgressIndicator(color = ink, strokeWidth = 1.5.dp, modifier = Modifier.size(11.dp))
            } else {
                Text(stringResource(label), color = ink, fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 10.sp, maxLines = 1)
            }
        }
    }
}

/** "5 module updates available", with the first two of them stacked at the end; opens the updates sheet */
@Composable
internal fun UpdatesRow(pending: List<PendingUpdate>, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .height(65.dp)
            .clip(CardShape)
            .background(BrowserRaised)
            .clickable(onClick = onClick)
            .padding(start = 23.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.sync), null, tint = Color.White, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(18.dp))
        Text(
            pluralStringResource(R.plurals.module_updates_available, pending.size, pending.size),
            color = Color.White, fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 17.sp, letterSpacing = (-0.6).sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(10.dp))
        Box(Modifier.size(width = 46.dp, height = 43.dp)) {
            pending.getOrNull(1)?.let { UpdateLogo(it, 35, Modifier) }
            pending.firstOrNull()?.let { first ->
                UpdateLogo(first, 35, if (pending.size > 1) Modifier.offset(x = 11.dp, y = 8.dp) else Modifier.align(Alignment.Center))
            }
        }
    }
}

/** a waiting update's icon: the store's picture for a post, the module's own once it's in */
@Composable
internal fun UpdateLogo(update: PendingUpdate, size: Int, modifier: Modifier) {
    Box(modifier) {
        ModuleLogo(update.logoId, update.name, size = size, art = update.icon, corner = 0.23f, fromStore = update.fromStore)
    }
}

/** the grey stand-in for a card while the list is on its way, the same shape as the cards it waits for */
@Composable
internal fun BrowserBoneCard(modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().height(70.dp).clip(CardShape).background(BrowserCard).padding(start = 13.dp, end = 22.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(49.dp).clip(RoundedCornerShape(11.dp)).background(BrowserBone))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Box(Modifier.width(84.dp).height(12.dp).clip(RoundedCornerShape(6.dp)).background(BrowserBone))
            Box(Modifier.width(56.dp).height(8.dp).clip(RoundedCornerShape(4.dp)).background(BrowserBone))
            Box(Modifier.width(36.dp).height(5.dp).clip(RoundedCornerShape(3.dp)).background(BrowserBone))
        }
        Box(Modifier.width(49.dp).height(PillHeight).clip(RoundedCornerShape(PillHeight / 2)).background(BrowserPill))
    }
}

/** a message card in place of the list: signed out, not in the server yet, offline, and so on, with what to do about it */
@Composable
internal fun BrowserNote(
    title: String?,
    body: String,
    modifier: Modifier = Modifier,
    primary: String? = null,
    onPrimary: () -> Unit = {},
    secondary: String? = null,
    onSecondary: () -> Unit = {},
) {
    Column(modifier.fillMaxWidth().padding(top = 26.dp).clip(CardShape).background(BrowserCard).padding(20.dp)) {
        title?.let {
            Text(it, color = Color.White, fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Spacer(Modifier.height(8.dp))
        }
        Text(body, color = BrowserSoft, fontFamily = InterFontFamily, fontSize = 14.sp, lineHeight = 20.sp)
        primary?.let {
            Spacer(Modifier.height(16.dp))
            PillButton(text = it, filled = true, onClick = onPrimary)
        }
        secondary?.let {
            Spacer(Modifier.height(8.dp))
            PillButton(text = it, onClick = onSecondary)
        }
    }
}

/** the module's button on its own store page; the store list's cards use their own smaller pill */
@Composable
internal fun ActionPill(action: BrowserAction, fetching: Boolean, getLabel: Boolean = false, onClick: () -> Unit) {
    val label = when (action) {
        BrowserAction.Add -> if (getLabel) R.string.module_browser_get else R.string.module_browser_add
        BrowserAction.Update -> R.string.module_browser_update
        BrowserAction.Added -> R.string.module_browser_added
        BrowserAction.Locked -> R.string.module_browser_locked
        BrowserAction.Open -> R.string.module_browser_open
        BrowserAction.View -> R.string.module_browser_view
    }
    Box(
        modifier = Modifier
            .height(40.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(if (action.isBright) Color.White else BrowserPill)
            .clickable(enabled = !fetching && action != BrowserAction.Added, onClick = onClick)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (fetching) {
            CircularProgressIndicator(color = Color.Black, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
        } else {
            val ink = if (action.isBright) Color.Black else Color.White.copy(alpha = 0.8f)
            Text(stringResource(label), color = ink, fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
    }
}

// the pills that do something stand out in white; added and locked stay grey
private val BrowserAction.isBright get() = this == BrowserAction.Add || this == BrowserAction.Update || this == BrowserAction.Open || this == BrowserAction.View
