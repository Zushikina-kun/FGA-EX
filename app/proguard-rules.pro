-keepattributes LineNumberTable,SourceFile
-keep class org.opencv.core.CvException { *; }

# Enum constants go into SharedPreferences by name and come back through enumValueOf,
# so their names have to survive obfuscation.
-keep class io.github.fate_grand_automata.scripts.enums.* { *; }

# Slot models are matched by their literal `name` labels ("A".."F") in AI prompts, the
# knowledge base and the debug sidecar. `name` is now a literal `when` expression, but the
# objects are kept as well so any reflective consumer survives minification too.
-keep class io.github.fate_grand_automata.scripts.models.FieldSlot { *; }
-keep class io.github.fate_grand_automata.scripts.models.FieldSlot$* { *; }
-keep class io.github.fate_grand_automata.scripts.models.TeamSlot { *; }
-keep class io.github.fate_grand_automata.scripts.models.TeamSlot$* { *; }
