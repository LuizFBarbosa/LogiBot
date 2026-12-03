# Regras de R8 do app LogiBot.
# kotlinx.serialization, Hilt, Room e Navigation já trazem regras de consumidor nas bibliotecas.
# As fases são lidas por kotlinx.serialization a partir de classes @Serializable do :engine
# (LevelDto, ChapterDto...), cobertas pelas regras do plugin de serialização.

# Mantém nomes de arquivo/linha nos stack traces (útil para relatórios de crash locais).
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
