package dev.pyforge.ide.core.editor

import android.content.Context
import android.util.Log
import io.github.rosemoe.sora.lang.EmptyLanguage
import io.github.rosemoe.sora.lang.Language
import io.github.rosemoe.sora.langs.textmate.TextMateColorScheme
import io.github.rosemoe.sora.langs.textmate.TextMateLanguage
import io.github.rosemoe.sora.langs.textmate.registry.FileProviderRegistry
import io.github.rosemoe.sora.langs.textmate.registry.GrammarRegistry
import io.github.rosemoe.sora.langs.textmate.registry.ThemeRegistry
import io.github.rosemoe.sora.langs.textmate.registry.model.DefaultGrammarDefinition
import io.github.rosemoe.sora.langs.textmate.registry.model.ThemeModel
import io.github.rosemoe.sora.langs.textmate.registry.provider.AssetsFileResolver
import org.eclipse.tm4e.core.registry.IGrammarSource
import org.eclipse.tm4e.core.registry.IThemeSource

/**
 * Optional hook for Jedi-style or external LSP completion providers (connected
 * to Chaquopy AST/Jedi inspector or `editor-lsp` socket servers).
 */
fun interface PythonCompletionHook {
    fun complete(source: String, line: Int, column: Int): List<CompletionSuggestion>
}

data class CompletionSuggestion(
    val label: String,
    val detail: String = "",
    val kind: String = "symbol",
    val insertText: String = label,
)

/**
 * Offline TextMate grammar and theme registry for PyForge.
 * Loads bundled MIT-licensed grammars from assets/textmate/.
 */
object PyForgeTextMateRegistry {
    private const val TAG = "PyForgeTextMate"
    private const val THEME_PATH = "textmate/pyforge-obsidian.json"

    @Volatile
    private var initialized = false

    fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            try {
                val appCtx = context.applicationContext
                FileProviderRegistry.getInstance().addFileProvider(
                    AssetsFileResolver(appCtx.assets),
                )

                val themeRegistry = ThemeRegistry.getInstance()
                val themeStream = FileProviderRegistry.getInstance().tryGetInputStream(THEME_PATH)
                    ?: error("Missing bundled theme asset: $THEME_PATH")
                val themeSource = IThemeSource.fromInputStream(themeStream, THEME_PATH, null)
                val themeModel = ThemeModel(themeSource, "pyforge-obsidian").apply {
                    isDark = true
                }
                themeRegistry.loadTheme(themeModel, true)

                val grammarRegistry = GrammarRegistry.getInstance()
                grammarRegistry.loadGrammars(
                    listOf(
                        DefaultGrammarDefinition.withLanguageConfiguration(
                            IGrammarSource.fromInputStream(
                                FileProviderRegistry.getInstance()
                                    .tryGetInputStream("textmate/python.tmLanguage.json")!!,
                                "python.tmLanguage.json",
                                null,
                            ),
                            "textmate/python.lang-config.json",
                            "python",
                            "source.python",
                        ),
                        DefaultGrammarDefinition.withGrammarSource(
                            IGrammarSource.fromInputStream(
                                FileProviderRegistry.getInstance()
                                    .tryGetInputStream("textmate/json.tmLanguage.json")!!,
                                "json.tmLanguage.json",
                                null,
                            ),
                            "json",
                            "source.json",
                        ),
                        DefaultGrammarDefinition.withGrammarSource(
                            IGrammarSource.fromInputStream(
                                FileProviderRegistry.getInstance()
                                    .tryGetInputStream("textmate/markdown.tmLanguage.json")!!,
                                "markdown.tmLanguage.json",
                                null,
                            ),
                            "markdown",
                            "text.html.markdown",
                        ),
                        DefaultGrammarDefinition.withGrammarSource(
                            IGrammarSource.fromInputStream(
                                FileProviderRegistry.getInstance()
                                    .tryGetInputStream("textmate/html.tmLanguage.json")!!,
                                "html.tmLanguage.json",
                                null,
                            ),
                            "html",
                            "text.html.basic",
                        ),
                    ),
                )
                initialized = true
            } catch (t: Throwable) {
                Log.e(TAG, "Failed to initialize TextMate grammars", t)
            }
        }
    }

    fun createColorScheme(context: Context): TextMateColorScheme {
        ensureInitialized(context)
        return TextMateColorScheme.create(ThemeRegistry.getInstance())
    }

    fun createLanguageForExtension(
        context: Context,
        extension: String,
    ): Language {
        ensureInitialized(context)
        val scope = when (extension.lowercase()) {
            "py", "pyw", "pyi" -> "source.python"
            "json" -> "source.json"
            "md", "markdown" -> "text.html.markdown"
            "html", "htm" -> "text.html.basic"
            else -> return EmptyLanguage()
        }
        return runCatching {
            TextMateLanguage.create(scope, true).apply {
                tabSize = 4
                useTab(false)
            }
        }.getOrElse { err ->
            Log.w(TAG, "Falling back to EmptyLanguage for $scope", err)
            EmptyLanguage()
        }
    }
}
