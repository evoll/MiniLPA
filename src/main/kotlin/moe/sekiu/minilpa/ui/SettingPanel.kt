package moe.sekiu.minilpa.ui

import com.charleskorn.kaml.decodeFromStream
import com.charleskorn.kaml.encodeToStream
import com.formdev.flatlaf.FlatClientProperties
import com.formdev.flatlaf.FlatLaf
import com.formdev.flatlaf.extras.FlatSVGIcon
import com.jthemedetecor.OsThemeDetector
import java.awt.Color
import java.io.File
import java.util.*
import javax.swing.DefaultComboBoxModel
import javax.swing.JButton
import javax.swing.JCheckBox
import javax.swing.JComboBox
import javax.swing.JFormattedTextField
import javax.swing.JLabel
import javax.swing.JScrollPane
import javax.swing.JSeparator
import javax.swing.JSpinner
import javax.swing.SpinnerNumberModel
import javax.swing.JPasswordField
import javax.swing.JTextField
import javax.swing.JOptionPane
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener
import javax.swing.text.MaskFormatter
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.swing.Swing
import moe.sekiu.minilpa.BuildConfig
import moe.sekiu.minilpa.action
import moe.sekiu.minilpa.backend
import moe.sekiu.minilpa.cast
import moe.sekiu.minilpa.enableWhenChecked
import moe.sekiu.minilpa.language
import moe.sekiu.minilpa.languageFolder
import moe.sekiu.minilpa.logFolder
import moe.sekiu.minilpa.logger
import moe.sekiu.minilpa.lpacFolder
import moe.sekiu.minilpa.lpa.BackendRuntime
import moe.sekiu.minilpa.lpa.ESIMMiniLPARemoteServer
import moe.sekiu.minilpa.lpa.LocalProfileAssistant
import moe.sekiu.minilpa.mainFrame
import moe.sekiu.minilpa.model.Language
import moe.sekiu.minilpa.model.Setting
import moe.sekiu.minilpa.model.RemoteCard
import moe.sekiu.minilpa.noFocus
import moe.sekiu.minilpa.openExplorer
import moe.sekiu.minilpa.setting
import moe.sekiu.minilpa.setClipboard
import moe.sekiu.minilpa.ui.component.MiniGroup
import moe.sekiu.minilpa.ui.component.MiniThemePanel
import moe.sekiu.minilpa.updateTheme
import moe.sekiu.minilpa.yaml
import moe.sekiu.minilpa.CONSTANTS
import net.miginfocom.swing.MigLayout
import org.apache.commons.lang3.SystemUtils


class SettingPanel : MiniPanel()
{
    init
    {
        layout = MigLayout("wrap 1, fillX")
        separator(language.about)
        add(AboutPanel())
        separator(language.language)
        add(LanguagePanel())
        separator(language.log)
        add(LogPanel())
        separator(language.backend)
        add(BackendPanel())
        separator(language.behavior)
        add(BehaviorPanel())
        separator(language.appearance)
        add(AppearancePanel())
    }

    class AboutPanel : MiniPanel()
    {
        init
        {
            layout = MigLayout("", "[]20[]")
            val infoPanel = MiniPanel()
            infoPanel.layout = MigLayout("wrap 1, insets 0")
            infoPanel.add(MiniGroup(
                JLabel("eSIM MiniLPA ${BuildConfig.VERSION}").apply { putClientProperty(FlatClientProperties.STYLE_CLASS, "h3") },
                MiniPanel().apply {
                    layout = MigLayout("insets 2")
                    isOpaque = true
                    background = Color(128, 128, 128, 64)
                    putClientProperty(FlatClientProperties.STYLE, "arc: 8")
                    add(JLabel(BuildConfig.SHORT_COMMIT_ID).apply {
                        foreground = Color(128, 128, 128, 255)
                        putClientProperty(FlatClientProperties.STYLE, "font: \$mini.font")
                    })
                }
            ))
            infoPanel.add(JLabel(language.`runtime-version`.format("${SystemUtils.JAVA_VM_VERSION} ${SystemUtils.OS_ARCH}")))
            infoPanel.add(JLabel(language.VM.format("${SystemUtils.JAVA_VM_NAME}, ${SystemUtils.JAVA_VM_VENDOR}")))
            add(JLabel(FlatSVGIcon("icons/window.svg", 64, 64)))
            add(infoPanel, "top")
        }
    }

    class LanguagePanel : MiniPanel()
    {
        data class LanguageItem(val id : String, val language : Language)
        {
            override fun toString() : String = language.`language-name`
        }

        init
        {
            layout = MigLayout()
            val languageItems = mutableListOf<LanguageItem>()
            var currentLanguageItem : LanguageItem? = null
            languageFolder.listFiles { it -> it.name.endsWith(".yaml") }?.also {
                for (file in it)
                {
                    val language = file.inputStream().buffered().use { `in` -> yaml.decodeFromStream<Language>(`in`) }
                    file.outputStream().buffered().use { out -> yaml.encodeToStream(language, out) }
                    val languageItem = LanguageItem(file.nameWithoutExtension, language)
                    languageItems.add(languageItem)
                    if ("${setting.language}" == languageItem.id) currentLanguageItem = languageItem
                }
            }
            val languageSelector = JComboBox(languageItems.toTypedArray()).noFocus()
            languageSelector.selectedItem = currentLanguageItem
            languageSelector.addActionListener {
                val selectedItem = languageSelector.selectedItem.cast<LanguageItem>()
                if ("${setting.language}" == selectedItem.id) return@addActionListener
                setting.update { language = Locale.forLanguageTag(selectedItem.id.replace('_', '-')) }
                language = selectedItem.language
                mainFrame.boot()
            }
            val openLanguageFolder = JButton(language.`open-language-folder`).noFocus()
            openLanguageFolder.action { languageFolder.openExplorer() }
            add(MiniGroup(JLabel("${language.language}:"), languageSelector, openLanguageFolder))
        }
    }

    class LogPanel() : MiniPanel()
    {
        init
        {
            val openLatestLog = JButton(language.`open-latest-log`).noFocus().action { File(logFolder, "latest.log").openExplorer() }
            val openLogFolder = JButton(language.`open-log-floder`).noFocus().action { logFolder.openExplorer() }
            add(MiniGroup(openLatestLog, openLogFolder))
        }
    }

    class BackendPanel : MiniPanel()
    {
        val log = logger()
        init
        {
            layout = MigLayout("wrap 1")
            val remoteServerPanel = object : MiniPanel()
            {
                val port = JSpinner(SpinnerNumberModel(setting.remoteServer.port, 1, 65535, 1)).apply {
                    (editor as? JSpinner.NumberEditor)?.format?.isGroupingUsed = false
                }
                val token = JPasswordField(28).apply { isEditable = false }
                val status = JLabel(language.`remote-server-stopped`)
                val start = JButton(language.`remote-server-start`).noFocus()
                val stop = JButton(language.`remote-server-stop`).noFocus().apply { isEnabled = false }
                val copy = JButton(language.`remote-server-copy-token`).noFocus().apply { isEnabled = false }

                init
                {
                    layout = MigLayout("wrap 1, fillX")
                    add(JLabel(language.`remote-server`))
                    add(MiniGroup(JLabel(language.port), port))
                    add(MiniGroup(JLabel(language.`remote-token`), token))
                    add(MiniGroup(start, stop, copy))
                    add(status)
                    start.action {
                        val selectedPort = port.value as Int
                        try
                        {
                            token.text = ESIMMiniLPARemoteServer.start(selectedPort)
                            setting.update { remoteServer.port = selectedPort }
                            status.text = language.`remote-server-running`.format(selectedPort)
                            port.isEnabled = false
                            start.isEnabled = false
                            stop.isEnabled = true
                            copy.isEnabled = true
                        }
                        catch (failure : Exception)
                        {
                            status.text = failure.message ?: failure::class.simpleName ?: "Server start failed"
                        }
                    }
                    stop.action {
                        ESIMMiniLPARemoteServer.stop()
                        token.text = ""
                        status.text = language.`remote-server-stopped`
                        port.isEnabled = true
                        start.isEnabled = true
                        stop.isEnabled = false
                        copy.isEnabled = false
                    }
                    copy.action {
                        token.password.takeIf { it.isNotEmpty() }?.let { setClipboard(String(it)) }
                    }
                }
            }
            val lpacPanel = object : MiniPanel()
            {
                val version = JLabel(" ")
                init
                {
                    layout = MigLayout("wrap 1")
                    val openlpacFolder = JButton(language.`open-lpac-folder`).noFocus().action { lpacFolder.openExplorer() }
                    add(MiniGroup(version, openlpacFolder))

                    val aidMask = MaskFormatter(CONSTANTS.ISD_R_AID_FORMAT)
                    aidMask.setPlaceholderCharacter('0')

                    val customAid = JFormattedTextField(aidMask)
                    customAid.setValue(setting.lpac.custom_aid)
                    customAid.columns = 26
                    customAid.document.addDocumentListener(object : DocumentListener
                    {
                        override fun insertUpdate(ev : DocumentEvent) { setting.lpac.custom_aid = customAid.getText() }
                        override fun removeUpdate(ev : DocumentEvent) { }
                        override fun changedUpdate(ev : DocumentEvent) { }
                    })

                    val setAid_default = JButton(language.reset).noFocus().action { customAid.setValue(CONSTANTS.ISD_R_AID_DEFAULT) }
                    val setAid_5ber = JButton(language.`5ber`).noFocus().action { customAid.setValue(CONSTANTS.ISD_R_AID_5BER) }

                    add(MiniGroup(JLabel("ISD-R AID"), customAid, setAid_default, setAid_5ber))

                    add(JCheckBox(language.`libeuicc-apdu-debug`, setting.debug.libeuicc.apdu)
                        .noFocus().apply { action { setting.update { setting.debug.libeuicc.apdu = isSelected } } })
                    add(JCheckBox(language.`libeuicc-http-debug`, setting.debug.libeuicc.http)
                        .noFocus().apply { action { setting.update { setting.debug.libeuicc.http = isSelected } } })
                }

                override fun setVisible(visable : Boolean)
                {
                    if (visable) try { runBlocking { version.text = language.`lpac-version`.format(backend.getVersion()) } }
                    catch (_ : Throwable) { version.text = language.`lpac-version`.format(language.unknown) }
                    super.setVisible(visable)
                }
            }
            val remoteLPAPanel = object : MiniPanel()
            {
                val host = JTextField(setting.remoteLpa.host, 20)
                val port = JSpinner(SpinnerNumberModel(setting.remoteLpa.port, 1, 65535, 1)).apply {
                    (editor as? JSpinner.NumberEditor)?.format?.isGroupingUsed = false
                }
                val useTls = JCheckBox(language.`remote-use-tls`, setting.remoteLpa.useTls)
                val token = JPasswordField(setting.remoteLpa.token, 20)
                val status = JLabel(
                    if (BackendRuntime.isRemoteActive()) language.`remote-connected` else language.`remote-not-connected`
                )
                val connect = JButton(language.`remote-connect`).noFocus()

                init
                {
                    layout = MigLayout("wrap 1, fillX")
                    add(JLabel(language.`remote-endpoint`))
                    add(MiniGroup(JLabel(language.host), host, JLabel(language.port), port))
                    add(MiniGroup(JLabel(language.`remote-token`), token))
                    add(useTls)
                    connect.action {
                        val endpoint = try { RemoteCard(host.text.trim(), port.value as Int, useTls.isSelected, String(token.password)) }
                        catch (th : IllegalArgumentException)
                        {
                            JOptionPane.showMessageDialog(this, th.message, language.`operation-failed-title`, JOptionPane.ERROR_MESSAGE)
                            return@action
                        }
                        connect.isEnabled = false
                        status.text = language.initializing
                        GlobalScope.launch(Dispatchers.IO) {
                            try
                            {
                                BackendRuntime.connectRemote(endpoint)
                                withContext(Dispatchers.Swing) {
                                    setting.update {
                                        backend = Setting.Backend.RemoteLPA
                                        remoteLpa.host = endpoint.host
                                        remoteLpa.port = endpoint.port
                                        remoteLpa.useTls = endpoint.useTls
                                        remoteLpa.token = endpoint.token
                                    }
                                    Setting.Backend.RemoteLPA.updateOperationButtonAppearances()
                                    status.text = language.`remote-connected`
                                    LocalProfileAssistant.refreshDeviceData()
                                }
                            } catch (th : Throwable)
                            {
                                logger().warn(
                                    "Remote LPA connection failed for {}:{} (TLS={})",
                                    endpoint.host,
                                    endpoint.port,
                                    endpoint.useTls,
                                    th
                                )
                                withContext(Dispatchers.Swing) {
                                    status.text = language.`remote-connection-failed`.format(th.message ?: th::class.simpleName)
                                    status.toolTipText = th.message
                                }
                            } finally
                            {
                                withContext(Dispatchers.Swing) { connect.isEnabled = true }
                            }
                        }
                    }
                    add(connect)
                    add(status)
                }
            }
            val dataModel = object : DefaultComboBoxModel<Setting.Backend>(Setting.Backend.entries.toTypedArray())
            {
                override fun setSelectedItem(selected : Any?)
                {
                    super.setSelectedItem(selected)
                    if (selected is Setting.Backend)
                    {
                        when(selected)
                        {
                            Setting.Backend.LPACExecutor -> {
                                BackendRuntime.selectLocalBackend()
                                lpacPanel.isVisible = true
                                remoteLPAPanel.isVisible = false
                                LocalProfileAssistant.refreshDeviceData()
                            }
                            Setting.Backend.RemoteLPA -> {
                                lpacPanel.isVisible = false
                                remoteLPAPanel.isVisible = true
                            }
                        }
                    }
                }
            }
            dataModel.selectedItem = setting.backend
            val backendSelector = JComboBox(dataModel).noFocus()
            add(remoteServerPanel)
            add(MiniGroup(JLabel("${language.backend}:"), backendSelector))
            add(lpacPanel, "hidemode 3")
            add(remoteLPAPanel, "hidemode 3")
        }
    }

    class BehaviorPanel : MiniPanel()
    {
        init
        {
            layout = MigLayout("wrap 1")
            val installProcess = JCheckBox(language.`process-install-notification`, setting.`notification-behavior`.install.process).noFocus()
            val installRemove = JCheckBox(language.`and-remove`, setting.`notification-behavior`.install.remove).noFocus()
            installProcess.enableWhenChecked(installRemove)
            installProcess.action { setting.update { `notification-behavior`.install.process = installProcess.isSelected } }
            installRemove.action { setting.update { `notification-behavior`.install.remove = installRemove.isSelected } }
            add(MiniGroup(installProcess, installRemove))

            val deleteProcess = JCheckBox(language.`process-delete-notification`, setting.`notification-behavior`.delete.process).noFocus()
            val deleteRemove = JCheckBox(language.`and-remove`, setting.`notification-behavior`.delete.remove).noFocus()
            deleteProcess.enableWhenChecked(deleteRemove)
            deleteProcess.action { setting.update { `notification-behavior`.delete.process = deleteProcess.isSelected } }
            deleteRemove.action { setting.update { `notification-behavior`.delete.remove = deleteRemove.isSelected } }
            add(MiniGroup(deleteProcess, deleteRemove))

            val enableProcess = JCheckBox(language.`process-enable-notification`, setting.`notification-behavior`.enable.process).noFocus()
            val enableRemove = JCheckBox(language.`and-remove`, setting.`notification-behavior`.enable.remove).noFocus()
            enableProcess.enableWhenChecked(enableRemove)
            enableProcess.action { setting.update { `notification-behavior`.enable.process = enableProcess.isSelected } }
            enableRemove.action { setting.update { `notification-behavior`.enable.remove = enableRemove.isSelected } }
            add(MiniGroup(enableProcess, enableRemove))

            val disableProcess = JCheckBox(language.`process-disable-notification`, setting.`notification-behavior`.disable.process).noFocus()
            val disableRemove = JCheckBox(language.`and-remove`, setting.`notification-behavior`.disable.remove).noFocus()
            disableProcess.enableWhenChecked(disableRemove)
            disableProcess.action { setting.update { `notification-behavior`.disable.process = disableProcess.isSelected } }
            disableRemove.action { setting.update { `notification-behavior`.disable.remove = disableRemove.isSelected } }
            add(MiniGroup(disableProcess, disableRemove))
        }
    }

    class AppearancePanel : MiniPanel()
    {
        init
        {
            layout = MigLayout("wrap 1")
            val emojiDesignSelector = JComboBox(Setting.EmojiDesign.entries.toTypedArray()).noFocus()
            emojiDesignSelector.selectedItem = setting.`emoji-design`
            emojiDesignSelector.addActionListener {
                val selectedItem = emojiDesignSelector.selectedItem.cast<Setting.EmojiDesign>()
                if (setting.`emoji-design` == selectedItem) return@addActionListener
                setting.update { `emoji-design` = selectedItem }
                FlatLaf.updateUI()
            }
            val themePanel = ThemePanel()
            val autoNightModeSelector = JComboBox(Setting.AutoNightMode.entries.toTypedArray()).noFocus()
            autoNightModeSelector.selectedItem = setting.`auto-night-mode`
            autoNightModeSelector.addActionListener {
                val selectedItem = autoNightModeSelector.selectedItem.cast<Setting.AutoNightMode>()
                if (setting.`auto-night-mode` == selectedItem) return@addActionListener
                setting.update { `auto-night-mode` = selectedItem }
                updateTheme.accept(OsThemeDetector.getDetector().isDark)
                themePanel.setNightTimeThemePanelEnable(selectedItem == Setting.AutoNightMode.SYSTEM)
            }
            add(MiniGroup(JLabel("${language.`emoji-design`}:"), emojiDesignSelector))
            add(MiniGroup(JLabel("${language.`auto-night-mode`}:"), autoNightModeSelector))
            add(themePanel)
        }

        class ThemePanel() : MiniPanel()
        {
            val setNightTimeThemePanelEnable : (Boolean) -> Unit

            init
            {
                layout = MigLayout("insets 2, wrap 2", "[]20[]")
                val dayTimeLabel = JLabel(language.`daytime-theme`)
                dayTimeLabel.putClientProperty(FlatClientProperties.STYLE_CLASS, "h4")
                val dayTimeThemePanel = MiniThemePanel(Setting::`daytime-theme`)
                val nightTimeLabel = JLabel(language.`nighttime-theme`)
                nightTimeLabel.putClientProperty(FlatClientProperties.STYLE_CLASS, "h4")
                val nightTimeThemePanel = MiniThemePanel(Setting::`nighttime-theme`)
                setNightTimeThemePanelEnable = {
                    nightTimeLabel.isEnabled = it
                    nightTimeThemePanel.isEnabled = it
                }
                setNightTimeThemePanelEnable(setting.`auto-night-mode` == Setting.AutoNightMode.SYSTEM)
                add(dayTimeLabel, "al center")
                add(nightTimeLabel, "al center")
                add(JScrollPane(dayTimeThemePanel))
                add(JScrollPane(nightTimeThemePanel))
            }
        }
    }

    private fun separator(text : String)
    {
        add(JLabel(text), "split 2")
        add(JSeparator(), "growX")
    }
}
