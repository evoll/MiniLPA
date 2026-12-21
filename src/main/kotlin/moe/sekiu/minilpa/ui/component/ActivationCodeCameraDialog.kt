package moe.sekiu.minilpa.ui.component

import com.github.sarxos.webcam.Webcam
import java.awt.BorderLayout
import java.awt.Dimension
import java.awt.Image
import java.awt.Window
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import javax.swing.ImageIcon
import javax.swing.JButton
import javax.swing.JDialog
import javax.swing.JLabel
import javax.swing.JOptionPane
import javax.swing.JPanel
import javax.swing.SwingConstants
import javax.swing.SwingUtilities
import javax.swing.border.EmptyBorder
import moe.sekiu.minilpa.language
import moe.sekiu.minilpa.model.ActivationCode
import moe.sekiu.minilpa.parseActivationCode

internal class ActivationCodeCameraDialog(
    private val parentWindow : Window,
    private val onCode : (ActivationCode) -> Unit
) : JDialog(parentWindow, language.`scan-activation-code`, ModalityType.APPLICATION_MODAL)
{
    private val scanning = AtomicBoolean(false)
    private val activeCamera = AtomicReference<Webcam?>(null)
    private val preview = JLabel(language.`camera-opening`, SwingConstants.CENTER)

    init
    {
        defaultCloseOperation = DISPOSE_ON_CLOSE
        preview.preferredSize = Dimension(640, 480)

        val content = JPanel(BorderLayout(8, 8))
        content.border = EmptyBorder(12, 12, 12, 12)
        content.add(JLabel(language.`camera-scan-instructions`), BorderLayout.NORTH)
        content.add(preview, BorderLayout.CENTER)
        content.add(JButton(language.`camera-cancel`).apply {
            addActionListener { dispose() }
        }, BorderLayout.SOUTH)
        contentPane = content

        pack()
        setLocationRelativeTo(parentWindow)
        isResizable = false
    }

    fun showScanner()
    {
        if (!scanning.compareAndSet(false, true)) return
        Thread(::scan, "eSIM-MiniLPA-camera-scanner").apply {
            isDaemon = true
            start()
        }
        isVisible = true
    }

    override fun dispose()
    {
        scanning.set(false)
        activeCamera.getAndSet(null)?.let { webcam ->
            runCatching { webcam.close() }
        }
        super.dispose()
    }

    private fun scan()
    {
        var webcam : Webcam? = null
        try
        {
            webcam = Webcam.getDefault() ?: throw IllegalStateException("No camera available")
            activeCamera.set(webcam)
            webcam.viewSizes
                .minByOrNull { kotlin.math.abs(it.width - 640) + kotlin.math.abs(it.height - 480) }
                ?.let { webcam.viewSize = it }
            check(webcam.open()) { "Could not open camera" }

            while (scanning.get())
            {
                val image = webcam.image
                if (image == null)
                {
                    Thread.sleep(100)
                    continue
                }

                val activationCode = runCatching { image.parseActivationCode() }.getOrNull()
                if (activationCode != null)
                {
                    scanning.set(false)
                    SwingUtilities.invokeLater {
                        if (isDisplayable)
                        {
                            dispose()
                            onCode(activationCode)
                        }
                    }
                    break
                }

                val scaledImage = image.getScaledInstance(640, 480, Image.SCALE_FAST)
                SwingUtilities.invokeLater {
                    if (scanning.get() && isDisplayable)
                    {
                        preview.icon = ImageIcon(scaledImage)
                        preview.text = ""
                    }
                }
                Thread.sleep(150)
            }
        }
        catch (_ : Exception)
        {
            showCameraUnavailable()
        }
        catch (_ : LinkageError)
        {
            showCameraUnavailable()
        }
        finally
        {
            webcam?.let { runCatching { it.close() } }
            activeCamera.compareAndSet(webcam, null)
        }
    }

    private fun showCameraUnavailable()
    {
        if (!scanning.compareAndSet(true, false)) return
        SwingUtilities.invokeLater {
            if (isDisplayable)
            {
                dispose()
                JOptionPane.showMessageDialog(
                    parentWindow,
                    language.`camera-not-available`,
                    language.`operation-failed-title`,
                    JOptionPane.ERROR_MESSAGE
                )
            }
        }
    }
}
