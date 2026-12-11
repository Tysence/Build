package com.example

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.media.ExifInterface
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.data.backup.BackupJsonCodec
import com.example.data.backup.BackupParseOutcome
import com.example.data.local.IslePrefsState
import com.example.data.local.NotePhotoStorage
import com.example.data.local.ProfileAvatarProcessor
import com.example.data.local.ProfilePhotoResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ProfileAvatarUnitTest {

    @Test
    fun computeInSampleSize_keepsLongestSideAtOrBelow1024() {
        assertEquals(1, ProfileAvatarProcessor.computeInSampleSize(800, 600))
        assertEquals(1, ProfileAvatarProcessor.computeInSampleSize(1024, 1024))
        assertEquals(2, ProfileAvatarProcessor.computeInSampleSize(2048, 1536))
        assertEquals(4, ProfileAvatarProcessor.computeInSampleSize(4000, 3000))
        assertEquals(8, ProfileAvatarProcessor.computeInSampleSize(6000, 8000))
        assertTrue(4000 / ProfileAvatarProcessor.computeInSampleSize(4000, 3000) <= 1024)
    }

    @Test
    fun exifOrientationToTransform_mapsAllOrientationsCorrectly() {
        assertEquals(0f, ProfileAvatarProcessor.exifOrientationToTransform(ExifInterface.ORIENTATION_NORMAL).rotationDegrees, 0.01f)
        assertFalse(ProfileAvatarProcessor.exifOrientationToTransform(ExifInterface.ORIENTATION_NORMAL).flipHorizontal)

        val r90 = ProfileAvatarProcessor.exifOrientationToTransform(ExifInterface.ORIENTATION_ROTATE_90)
        assertEquals(90f, r90.rotationDegrees, 0.01f)
        assertFalse(r90.flipHorizontal)

        val r180 = ProfileAvatarProcessor.exifOrientationToTransform(ExifInterface.ORIENTATION_ROTATE_180)
        assertEquals(180f, r180.rotationDegrees, 0.01f)
        assertFalse(r180.flipHorizontal)

        val r270 = ProfileAvatarProcessor.exifOrientationToTransform(ExifInterface.ORIENTATION_ROTATE_270)
        assertEquals(270f, r270.rotationDegrees, 0.01f)
        assertFalse(r270.flipHorizontal)

        val flipH = ProfileAvatarProcessor.exifOrientationToTransform(ExifInterface.ORIENTATION_FLIP_HORIZONTAL)
        assertEquals(0f, flipH.rotationDegrees, 0.01f)
        assertTrue(flipH.flipHorizontal)
    }

    @Test
    fun computeCenterSquareCrop_centersLandscapePortraitAndSquare() {
        val landscape = ProfileAvatarProcessor.computeCenterSquareCrop(1000, 600)
        assertEquals(200, landscape.left)
        assertEquals(0, landscape.top)
        assertEquals(600, landscape.size)

        val portrait = ProfileAvatarProcessor.computeCenterSquareCrop(600, 1000)
        assertEquals(0, portrait.left)
        assertEquals(200, portrait.top)
        assertEquals(600, portrait.size)

        val square = ProfileAvatarProcessor.computeCenterSquareCrop(512, 512)
        assertEquals(0, square.left)
        assertEquals(0, square.top)
        assertEquals(512, square.size)
    }

    @Test
    fun backupCodec_roundTripsProfileAvatarBase64AndRejectsOversizedAvatar() {
        val fakeAvatar = ByteArray(1024) { (it * 31 and 0xFF).toByte() }
        val json = BackupJsonCodec.encode(
            prefs = IslePrefsState(profileName = "Maya"),
            dailyUsage = emptyList(),
            excludedApps = emptyList(),
            appLimits = emptyList(),
            placedPieces = emptyList(),
            plannedBlocks = emptyList(),
            profileAvatarBytes = fakeAvatar
        )
        val outcome = BackupJsonCodec.parseAndValidate(json)
        assertTrue(outcome is BackupParseOutcome.Valid)
        val parsed = (outcome as BackupParseOutcome.Valid).backup
        assertArrayEquals(fakeAvatar, parsed.profileAvatarBytes)

        // Oversized (> 150 KB) avatar is omitted on encode
        val hugeAvatar = ByteArray(BackupJsonCodec.MAX_PROFILE_AVATAR_BYTES + 10) { 1 }
        val jsonNoHuge = BackupJsonCodec.encode(
            prefs = IslePrefsState(profileName = "Maya"),
            dailyUsage = emptyList(),
            excludedApps = emptyList(),
            appLimits = emptyList(),
            placedPieces = emptyList(),
            plannedBlocks = emptyList(),
            profileAvatarBytes = hugeAvatar
        )
        val outcome2 = BackupJsonCodec.parseAndValidate(jsonNoHuge)
        assertTrue(outcome2 is BackupParseOutcome.Valid)
        assertNull((outcome2 as BackupParseOutcome.Valid).backup.profileAvatarBytes)
    }

    @Test
    fun saveFromUri_withValidJpeg_produces512SquareUnder150KbAndUniqueFilenames() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val srcFile = File(context.cacheDir, "test_gallery_photo.jpg")
        val bmp = Bitmap.createBitmap(1200, 800, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.rgb(42, 136, 178))
        FileOutputStream(srcFile).use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
        }
        bmp.recycle()

        val uri = Uri.fromFile(srcFile)
        val first = ProfileAvatarProcessor.saveFromUri(context, uri, nowMs = 1_700_000_000_000L)
        assertTrue("Expected Ok result, got $first", first is ProfilePhotoResult.Ok)
        val savedFile = File((first as ProfilePhotoResult.Ok).filePath)
        assertTrue("Saved avatar file must exist", savedFile.exists())
        assertTrue(
            "Saved avatar must be under 150 KB, was ${savedFile.length()}",
            savedFile.length() in 1L..ProfileAvatarProcessor.MAX_BACKUP_AVATAR_BYTES.toLong()
        )
        val decodedBounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(savedFile.absolutePath, decodedBounds)
        assertEquals(ProfileAvatarProcessor.OUTPUT_SIZE_PX, decodedBounds.outWidth)
        assertEquals(ProfileAvatarProcessor.OUTPUT_SIZE_PX, decodedBounds.outHeight)

        // Saving again at the exact same timestamp generates a distinct path so cache & Compose refresh immediately
        val second = ProfileAvatarProcessor.saveFromUri(context, uri, nowMs = 1_700_000_000_000L)
        assertTrue("Expected second Ok result, got $second", second is ProfilePhotoResult.Ok)
        assertNotEquals(first.filePath, (second as ProfilePhotoResult.Ok).filePath)
    }

    @Test
    fun saveFromUri_withMissingUri_returnsUnreadable() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val missingFile = File(context.cacheDir, "does_not_exist_photo.jpg")
        if (missingFile.exists()) missingFile.delete()

        val result = ProfileAvatarProcessor.saveFromUri(context, Uri.fromFile(missingFile))
        assertEquals(ProfilePhotoResult.Unreadable, result)
    }

    @Test
    fun notePhotoStorage_saveFromUri_persistsValidJpeg() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val srcFile = File(context.cacheDir, "test_note_photo.jpg")
        val bmp = Bitmap.createBitmap(960, 640, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.rgb(90, 160, 110))
        FileOutputStream(srcFile).use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
        }
        bmp.recycle()

        val result = NotePhotoStorage.saveFromUri(context, Uri.fromFile(srcFile))
        assertTrue("Expected Ok result for note photo, got $result", result is ProfilePhotoResult.Ok)
        val saved = File((result as ProfilePhotoResult.Ok).filePath)
        assertTrue("Saved note photo must exist and be non-empty", saved.exists() && saved.length() > 0L)
    }
}
