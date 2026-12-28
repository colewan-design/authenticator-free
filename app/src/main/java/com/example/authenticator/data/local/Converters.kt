package com.example.authenticator.data.local

import androidx.room.TypeConverter
import com.example.authenticator.core.crypto.OtpAlgorithm
import com.example.authenticator.core.crypto.OtpType
import com.example.authenticator.domain.model.VaultItemType
import java.util.UUID

/** Stores UUIDs and enums as readable, stable TEXT values. */
class Converters {
    @TypeConverter
    fun uuidToString(value: UUID?): String? = value?.toString()

    @TypeConverter
    fun stringToUuid(value: String?): UUID? = value?.let(UUID::fromString)

    @TypeConverter
    fun otpTypeToString(value: OtpType): String = value.name

    @TypeConverter
    fun stringToOtpType(value: String): OtpType = OtpType.valueOf(value)

    @TypeConverter
    fun algorithmToString(value: OtpAlgorithm): String = value.name

    @TypeConverter
    fun stringToAlgorithm(value: String): OtpAlgorithm = OtpAlgorithm.valueOf(value)

    @TypeConverter
    fun itemTypeToString(value: VaultItemType): String = value.name

    @TypeConverter
    fun stringToItemType(value: String): VaultItemType = VaultItemType.valueOf(value)
}
