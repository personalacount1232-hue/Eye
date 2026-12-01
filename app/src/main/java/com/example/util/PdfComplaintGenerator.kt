package com.example.util

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.example.model.CivicDepartmentContact
import com.example.model.CivicReport
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object PdfComplaintGenerator {

    fun generateComplaintPdf(
        context: Context,
        report: CivicReport,
        department: CivicDepartmentContact,
        senderName: String
    ): Uri {
        val pdfDocument = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
        val page = pdfDocument.startPage(pageInfo)
        val canvas: Canvas = page.canvas

        val titlePaint = Paint().apply {
            color = Color.parseColor("#164E63")
            textSize = 20f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subtitlePaint = Paint().apply {
            color = Color.parseColor("#475569")
            textSize = 11f
        }
        val headerPaint = Paint().apply {
            color = Color.parseColor("#0F172A")
            textSize = 13f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = TextPaint().apply {
            color = Color.parseColor("#1E293B")
            textSize = 11.5f
        }
        val monoPaint = Paint().apply {
            color = Color.parseColor("#0F172A")
            textSize = 10.5f
            typeface = Typeface.MONOSPACE
        }
        val linePaint = Paint().apply {
            color = Color.parseColor("#CBD5E1")
            strokeWidth = 1.2f
        }

        val left = 44f
        val contentWidth = 507
        var y = 52f

        // Banner header
        canvas.drawText("COMMUNITYEYE CIVIC ACTION PACKET", left, y, titlePaint)
        y += 18f
        val dateFormatted = SimpleDateFormat("yyyy-MM-dd HH:mm z", Locale.US)
            .format(report.createdAt?.toDate() ?: Date())
        canvas.drawText("Formal Municipal Service & Escalation Request  |  Ref: CE-${report.id.take(8).uppercase()}", left, y, subtitlePaint)
        y += 14f
        canvas.drawLine(left, y, left + contentWidth, y, linePaint)
        y += 22f

        // Recipient block
        canvas.drawText("TO: ${department.departmentName} (${department.jurisdiction})", left, y, headerPaint)
        y += 16f
        canvas.drawText("Email: ${department.email}   |   Phone: ${department.phone}", left, y, subtitlePaint)
        y += 16f
        canvas.drawText("Submitted via CommunityEye by: $senderName", left, y, subtitlePaint)
        y += 22f

        // Incident Summary Box
        val boxPaint = Paint().apply {
            color = Color.parseColor("#F1F5F9")
            style = Paint.Style.FILL
        }
        canvas.drawRect(left, y, left + contentWidth, y + 92f, boxPaint)
        var boxY = y + 20f
        canvas.drawText("INCIDENT: ${report.headline}", left + 12f, boxY, headerPaint)
        boxY += 18f
        canvas.drawText(
            "Category: ${report.categoryEnum.label}   |   Severity: ${report.severityEnum.label}   |   Status: ${report.statusEnum.label}",
            left + 12f,
            boxY,
            bodyPaint
        )
        boxY += 18f
        val coordText = String.format(
            Locale.US,
            "GPS: %.5f, %.5f%s   |   Location: %s",
            report.latitude,
            report.longitude,
            if (report.locationFuzzed) " (150m Privacy Block)" else "",
            report.locationLabel
        )
        canvas.drawText(coordText, left + 12f, boxY, monoPaint)
        boxY += 18f
        canvas.drawText(
            "Observed Timestamp: $dateFormatted   |   Community Seconds: ${report.upvoteCount}",
            left + 12f,
            boxY,
            monoPaint
        )
        y += 112f

        // Description
        canvas.drawText("Description & Civic Impact", left, y, headerPaint)
        y += 12f
        val descText = report.description.ifBlank {
            "Resident documented an active ${report.categoryEnum.label.lowercase()} issue requiring municipal inspection at ${report.locationLabel}."
        }
        val staticLayout = StaticLayout.Builder.obtain(descText, 0, descText.length, bodyPaint, contentWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(3f, 1f)
            .build()
        canvas.save()
        canvas.translate(left, y)
        staticLayout.draw(canvas)
        canvas.restore()
        y += staticLayout.height + 20f

        // Photo Evidence
        val bitmap = PrivacyRedactor.decodeBase64ToBitmap(report.photoBase64)
        if (bitmap != null) {
            canvas.drawText("Photographic Evidence (Privacy-Redacted On-Device)", left, y, headerPaint)
            y += 10f
            val maxImgW = 360
            val maxImgH = 240
            val ratio = minOf(maxImgW.toFloat() / bitmap.width, maxImgH.toFloat() / bitmap.height, 1f)
            val drawW = (bitmap.width * ratio).toInt()
            val drawH = (bitmap.height * ratio).toInt()
            val destRect = Rect(left.toInt(), y.toInt(), left.toInt() + drawW, y.toInt() + drawH)
            canvas.drawBitmap(bitmap, null, destRect, null)
            y += drawH + 18f
        }

        // Footer
        canvas.drawLine(left, 770f, left + contentWidth, 770f, linePaint)
        canvas.drawText(
            "Generated by CommunityEye. Bystander faces and license plates are blurred on-device prior to export.",
            left,
            790f,
            subtitlePaint
        )
        canvas.drawText(
            "Please reply to confirm ticket assignment or update case CE-${report.id.take(8).uppercase()}.",
            left,
            806f,
            subtitlePaint
        )

        pdfDocument.finishPage(page)

        val dir = File(context.cacheDir, "complaints").apply { mkdirs() }
        val file = File(dir, "CommunityEye_Complaint_${report.id.take(10)}.pdf")
        FileOutputStream(file).use { out ->
            pdfDocument.writeTo(out)
        }
        pdfDocument.close()

        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }
}
