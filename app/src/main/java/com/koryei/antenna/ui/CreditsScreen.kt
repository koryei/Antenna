package com.koryei.antenna.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import com.koryei.antenna.R

/**
 * Who made what is in the app. The licences ask for this to travel with the work, so it is inside the
 * app and not only beside the source. The text is res/raw/credits.txt.
 */
@Composable
fun CreditsScreen() {
    val resources = LocalResources.current
    val blocks = remember {
        resources.openRawResource(R.raw.credits).bufferedReader().use { it.readText() }.trim().split("\n\n")
    }
    Row(Modifier.fillMaxSize().padding(horizontal = SideMargin)) {
        Column(Modifier.width(268.dp).padding(top = 40.dp)) {
            Text("Credits", style = HeroType)
            Text("Up and Down to read. Back returns to Settings.", Modifier.padding(top = 14.dp), style = BodyType)
        }
        Spacer(Modifier.width(44.dp))
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxHeight(),
            contentPadding = PaddingValues(top = 40.dp, bottom = 80.dp, start = 8.dp, end = 8.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            items(blocks.size) { index ->
                val block = blocks[index]
                // Every block takes focus, which is what lets the remote scroll the page.
                FocusSurface(
                    onClick = {},
                    modifier = Modifier.fillMaxWidth().restorable("credit:$index", isDefault = index == 0),
                    focusedContainer = PanelFocused, focusedContent = Color.White, ring = false,
                ) {
                    val heading = block.startsWith("# ")
                    Text(
                        block.removePrefix("# "),
                        Modifier.padding(horizontal = 18.dp, vertical = if (heading) 10.dp else 8.dp),
                        style = if (heading) HeadingType else BodyType,
                        fontWeight = if (heading) FontWeight.SemiBold else FontWeight.Normal,
                    )
                }
            }
        }
    }
}
