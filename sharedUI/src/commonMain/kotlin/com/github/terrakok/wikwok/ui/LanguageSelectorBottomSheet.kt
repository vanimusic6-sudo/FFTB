package com.github.terrakok.wikwok.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.terrakok.wikwok.data.Language
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.vectorResource
import wikwok.composeapp.generated.resources.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LanguageSelectorBottomSheet(
    isVisible: Boolean,
    selectedLanguage: Language,
    languages: List<Language>,
    onLanguageSelected: (Language) -> Unit,
    onDismiss: () -> Unit
) {
    if (isVisible) {
        var query by remember { mutableStateOf("") }
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val scope = rememberCoroutineScope()
        val filtered = remember(query, languages, selectedLanguage) {
            languages.filter { it.name.contains(query, true) || it.code.contains(query, true) ||
                (it.code == "ru" && "Русский".contains(query, true)) }
                .sortedByDescending { it.code == selectedLanguage.code }
        }
        ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState,
            shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
            containerColor = Color(0xFF202124), contentColor = Color.White,
            scrimColor = Color.Black.copy(alpha = .45f), dragHandle = null) {
            Column(Modifier.fillMaxWidth().background(Color(0xFF202124))
                .padding(horizontal = 18.dp)) {
                Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp, bottom = 16.dp)
                    .size(width = 36.dp, height = 4.dp).background(Color.White.copy(alpha = .32f), CircleShape))
                Text(stringResource(Res.string.select_language), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(15.dp))
                BasicTextField(value = query, onValueChange = { query = it }, singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 16.sp), cursorBrush = SolidColor(Color.White),
                    modifier = Modifier.fillMaxWidth().frost(RoundedCornerShape(19.dp), strong = true),
                    decorationBox = { inner ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 15.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(vectorResource(Res.drawable.ic_search), null, tint = Color.White.copy(alpha = .5f), modifier = Modifier.size(19.dp))
                            Box(Modifier.weight(1f)) {
                                if (query.isEmpty()) Text(stringResource(Res.string.search_languages), color = Color.White.copy(alpha = .50f), fontSize = 16.sp)
                                inner()
                            }
                        }
                    })
                Spacer(Modifier.height(12.dp))
                LazyColumn(contentPadding = PaddingValues(bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.heightIn(max = 440.dp)) {
                    items(filtered, key = { it.code }) { language ->
                        val selected = language.code == selectedLanguage.code
                        val tint by animateColorAsState(if (selected) Color.White else Color.White.copy(alpha = .5f), FrostMotion.fade())
                        FrostPress(onClick = {
                            scope.launch { sheetState.hide(); onLanguageSelected(language) }
                        }, modifier = Modifier.fillMaxWidth().semantics { this.selected = selected },
                            glass = selected, selected = selected, shape = RoundedCornerShape(19.dp)) {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(37.dp), contentAlignment = Alignment.Center) {
                                    Text(language.code.uppercase(), color = tint, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                                Spacer(Modifier.width(13.dp))
                                Text(if (language.code == "ru") "Русский" else language.name,
                                    color = Color.White, fontSize = 16.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    modifier = Modifier.weight(1f))
                                if (selected) Icon(vectorResource(Res.drawable.ic_check), null, tint = Color.White, modifier = Modifier.size(21.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}
