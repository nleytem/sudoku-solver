package com.sudokuSolver

import net.sourceforge.tess4j.Tesseract
import nu.pattern.OpenCV
import org.apache.batik.transcoder.TranscoderInput
import org.apache.batik.transcoder.TranscoderOutput
import org.apache.batik.transcoder.image.PNGTranscoder
import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import java.awt.Color
import java.awt.Font
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.URI
import javax.imageio.ImageIO

// Define a custom exception for unsolvable puzzles for better error handling.
class UnsolvableSudokuException(
    message: String,
) : Exception(message)

object ImageProcessor {
    private val tesseract =
        Tesseract().apply {
            val tessDataPath = File("tessdata").absolutePath
            val tessDataDir = File(tessDataPath)
            if (!tessDataDir.exists()) {
                tessDataDir.mkdirs()
            }

            val trainedData = File(tessDataDir, "eng.traineddata")
            if (!trainedData.exists()) {
                println("Downloading eng.traineddata...")
                try {
                    val url = URI("https://github.com/tesseract-ocr/tessdata_best/raw/main/eng.traineddata").toURL()
                    url.openStream().use { input ->
                        trainedData.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                    println("Download complete.")
                } catch (e: Exception) {
                    println("Failed to download tessdata: ${e.message}")
                }
            }

            setDatapath(tessDataPath)
            setVariable("tessedit_char_whitelist", "123456789Il")
            setPageSegMode(7) // Treat the image as a single text line
        }

    init {
        OpenCV.loadShared()
    }

    fun processAndSolve(
        imageBytes: ByteArray,
        extension: String? = null,
    ): BufferedImage {
        var originalImage: BufferedImage?

        if (extension == "svg" || (imageBytes.size > 4 && String(imageBytes.sliceArray(0..3)).contains("svg", ignoreCase = true))) {
            originalImage = convertSvgToBufferedImage(imageBytes)
        } else {
            originalImage = ImageIO.read(ByteArrayInputStream(imageBytes))
        }

        if (originalImage == null) throw IOException("Invalid or unsupported image format")

        val mat = bufferedImageToMat(originalImage)

        // --- 1. Grid Detection ---
        val gray = Mat()
        Imgproc.cvtColor(mat, gray, Imgproc.COLOR_BGR2GRAY)
        Imgproc.GaussianBlur(gray, gray, Size(5.0, 5.0), 0.0)
        val thresh = Mat()
        Imgproc.adaptiveThreshold(gray, thresh, 255.0, Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C, Imgproc.THRESH_BINARY_INV, 11, 2.0)

        val contours = mutableListOf<MatOfPoint>()
        Imgproc.findContours(thresh, contours, Mat(), Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)

        var largestContour: MatOfPoint? = null
        var maxArea = 0.0
        for (contour in contours) {
            val area = Imgproc.contourArea(contour)
            if (area > maxArea) {
                val approx = MatOfPoint2f()
                val contour2f = MatOfPoint2f(*contour.toArray())
                val peri = Imgproc.arcLength(contour2f, true)
                Imgproc.approxPolyDP(contour2f, approx, 0.02 * peri, true)
                if (approx.total() == 4L) {
                    maxArea = area
                    largestContour = contour
                }
            }
        }

        if (largestContour == null) throw Exception("Sudoku grid not found")

        // --- 2. Perspective Warp ---
        val points = largestContour.toArray()
        val sortedPoints = sortPoints(points)
        val src = MatOfPoint2f(*sortedPoints)
        val side = 1080.0 // Use a high resolution for the warped grid
        val dst =
            MatOfPoint2f(
                Point(0.0, 0.0),
                Point(side, 0.0),
                Point(side, side),
                Point(0.0, side),
            )
        val transform = Imgproc.getPerspectiveTransform(src, dst)
        val warped = Mat()
        Imgproc.warpPerspective(mat, warped, transform, Size(side, side))

        // --- 3. Digit Recognition ---
        val grid = Array(9) { IntArray(9) }
        val cellSize = (side / 9).toInt()

        // Create a directory to store the debug images
        val debugDir = File("debug_cells")
        if (!debugDir.exists()) {
            debugDir.mkdirs()
        }

        for (i in 0 until 9) {
            for (j in 0 until 9) {
                val cell = warped.submat(Rect(j * cellSize, i * cellSize, cellSize, cellSize))

                val channels = mutableListOf<Mat>()
                Core.split(cell, channels)
                val cellGray = Mat()
                val temp = Mat()
                Core.min(channels[0], channels[1], temp)
                Core.min(temp, channels[2], cellGray)

                val margin = (cellSize * 0.15).toInt()
                val innerCell = cellGray.submat(Rect(margin, margin, cellSize - 2 * margin, cellSize - 2 * margin))

                Imgproc.medianBlur(innerCell, innerCell, 3)

                val threshCell = Mat()
                Imgproc.threshold(innerCell, threshCell, 0.0, 255.0, Imgproc.THRESH_BINARY_INV + Imgproc.THRESH_OTSU)

                // Sanity check: if the cell is almost entirely black or white, it's empty
                val whitePixels = Core.countNonZero(threshCell)
                val totalPixels = threshCell.rows() * threshCell.cols()
                val whitePercentage = whitePixels.toDouble() / totalPixels

                if (whitePercentage !in 0.05..0.95) {
                    grid[i][j] = 0
                    val emptyImage = BufferedImage(cellSize, cellSize, BufferedImage.TYPE_BYTE_GRAY)
                    ImageIO.write(emptyImage, "png", File(debugDir, "cell_${i}_${j}_empty.png"))
                    continue // Skip to the next cell
                }

                val digitContours = mutableListOf<MatOfPoint>()
                Imgproc.findContours(threshCell, digitContours, Mat(), Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE)

                var digitFound = false
                if (digitContours.isNotEmpty()) {
                    val significantContours = digitContours.filter { Imgproc.contourArea(it) > 20 }

                    if (significantContours.isNotEmpty()) {
                        val firstRect = Imgproc.boundingRect(significantContours.first())
                        var minX = firstRect.x
                        var minY = firstRect.y
                        var maxX = firstRect.x + firstRect.width
                        var maxY = firstRect.y + firstRect.height
                        for (c in significantContours.drop(1)) {
                            val r = Imgproc.boundingRect(c)
                            minX = minOf(minX, r.x)
                            minY = minOf(minY, r.y)
                            maxX = maxOf(maxX, r.x + r.width)
                            maxY = maxOf(maxY, r.y + r.height)
                        }

                        val digitROI = threshCell.submat(Rect(minX, minY, maxX - minX, maxY - minY))

                        val padded = Mat()
                        Core.copyMakeBorder(digitROI, padded, 30, 30, 30, 30, Core.BORDER_CONSTANT, Scalar(0.0))

                        Core.bitwise_not(padded, padded)

                        val digitImage = matToBufferedImage(padded)

                        var text = tesseract.doOCR(digitImage).trim()
                        text =
                            when (text) {
                                "I", "l" -> "1"
                                else -> text
                            }
                        grid[i][j] = text.filter { it.isDigit() }.toIntOrNull() ?: 0
                        digitFound = true
                    }
                }

                if (!digitFound) {
                    grid[i][j] = 0
                    val emptyImage = BufferedImage(cellSize, cellSize, BufferedImage.TYPE_BYTE_GRAY)
                    ImageIO.write(emptyImage, "png", File(debugDir, "cell_${i}_${j}_empty.png"))
                }
            }
        }

        val originalGrid = grid.map { it.clone() }.toTypedArray()

        if (!SudokuSolver.solve(grid)) {
            throw UnsolvableSudokuException("The puzzle has no solution. Some numbers may have been read incorrectly.")
        }

        val outputImage = matToBufferedImage(warped)
        val g2d = outputImage.createGraphics()
        g2d.color = Color.RED
        g2d.font = Font("Arial", Font.BOLD, (cellSize * 0.8).toInt())

        for (i in 0 until 9) {
            for (j in 0 until 9) {
                if (originalGrid[i][j] == 0) {
                    val x = j * cellSize + (cellSize * 0.25).toInt()
                    val y = i * cellSize + (cellSize * 0.8).toInt()
                    g2d.drawString(grid[i][j].toString(), x, y)
                }
            }
        }
        g2d.dispose()

        return outputImage
    }

    private fun convertSvgToBufferedImage(svgBytes: ByteArray): BufferedImage {
        val transcoder = PNGTranscoder()
        val input = TranscoderInput(ByteArrayInputStream(svgBytes))
        val outputStream = ByteArrayOutputStream()
        val output = TranscoderOutput(outputStream)
        transcoder.transcode(input, output)
        return ImageIO.read(ByteArrayInputStream(outputStream.toByteArray()))
    }

    private fun sortPoints(points: Array<Point>): Array<Point> {
        val sorted = Array(4) { Point() }
        val sums = points.map { it.x + it.y }
        sorted[0] = points[sums.indexOf(sums.minOrNull())]
        sorted[2] = points[sums.indexOf(sums.maxOrNull())]
        val diffs = points.map { it.y - it.x }
        sorted[1] = points[diffs.indexOf(diffs.minOrNull())]
        sorted[3] = points[diffs.indexOf(diffs.maxOrNull())]
        return sorted
    }

    private fun bufferedImageToMat(bi: BufferedImage): Mat {
        val newBi = BufferedImage(bi.width, bi.height, BufferedImage.TYPE_3BYTE_BGR)
        val g = newBi.createGraphics()
        g.drawImage(bi, 0, 0, null)
        g.dispose()
        val data = (newBi.raster.dataBuffer as java.awt.image.DataBufferByte).data
        val mat = Mat(newBi.height, newBi.width, CvType.CV_8UC3)
        mat.put(0, 0, data)
        return mat
    }

    private fun matToBufferedImage(mat: Mat): BufferedImage {
        val type = if (mat.channels() == 1) BufferedImage.TYPE_BYTE_GRAY else BufferedImage.TYPE_3BYTE_BGR
        val image = BufferedImage(mat.width(), mat.height(), type)
        val data = (image.raster.dataBuffer as java.awt.image.DataBufferByte).data
        mat.get(0, 0, data)
        return image
    }
}
