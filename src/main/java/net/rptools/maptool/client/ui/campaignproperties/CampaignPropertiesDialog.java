/*
 * This software Copyright by the RPTools.net development team, and
 * licensed under the Affero GPL Version 3 or, at your option, any later
 * version.
 *
 * MapTool Source Code is distributed in the hope that it will be
 * useful, but WITHOUT ANY WARRANTY; without even the implied warranty
 * of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 *
 * You should have received a copy of the GNU Affero General Public
 * License * along with this source Code.  If not, please visit
 * <https://www.gnu.org/licenses/> and specifically the Affero license
 * text at <https://www.gnu.org/licenses/agpl.html>.
 */
package net.rptools.maptool.client.ui.campaignproperties;

import static org.apache.commons.text.WordUtils.capitalize;
import static org.apache.commons.text.WordUtils.uncapitalize;

import com.google.protobuf.util.JsonFormat;
import com.jidesoft.dialog.ButtonPanel;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import javax.swing.*;
import javax.swing.event.HyperlinkEvent;
import javax.swing.event.HyperlinkListener;
import net.rptools.lib.FileUtil;
import net.rptools.maptool.client.AppConstants;
import net.rptools.maptool.client.AppUtil;
import net.rptools.maptool.client.MapTool;
import net.rptools.maptool.client.MapToolUtil;
import net.rptools.maptool.client.swing.*;
import net.rptools.maptool.client.ui.StaticMessageDialog;
import net.rptools.maptool.client.ui.token.BarTokenOverlay;
import net.rptools.maptool.client.ui.token.BooleanTokenOverlay;
import net.rptools.maptool.client.ui.zone.renderer.ZoneRenderer;
import net.rptools.maptool.language.I18N;
import net.rptools.maptool.model.*;
import net.rptools.maptool.server.proto.CampaignPropertiesDto;
import net.rptools.maptool.util.*;
import org.apache.commons.text.*;

public class CampaignPropertiesDialog extends AbeillePanel<CampaignPropertiesDialogView> {

  private final TokenPropertiesManagementPanel tokenPropertiesPanel =
      new TokenPropertiesManagementPanel();
  private TokenStatesController tokenStatesController;
  private TokenBarController tokenBarController;

  private JEditorPane getSightPanel() {
    return (JEditorPane) getComponent("sightPanel");
  }

  private JEditorPane getLightPanel() {
    return (JEditorPane) getComponent("lightPanel");
  }

  private JEditorPane getAuraPanel() {
    return (JEditorPane) getComponent("auraPanel");
  }

  private JEditorPane getHaloPanel() {
    return (JEditorPane) getComponent("haloPanel");
  }

  private JEditorPane getHaloHelp() {
    return (JEditorPane) getComponent("haloHelp");
  }

  private JEditorPane getAuraHelp() {
    return (JEditorPane) getComponent("auraHelp");
  }

  private JEditorPane getLightHelp() {
    return (JEditorPane) getComponent("lightHelp");
  }

  private JEditorPane getSightHelp() {
    return (JEditorPane) getComponent("sightHelp");
  }

  private Campaign campaign;
  private final Campaign draft = new Campaign();
  private final Set<String> importedTables = new HashSet<>();
  private List<?> initialOtherTabs;
  private final GenericDialogFactory dialogFactory =
      GenericDialog.getFactory()
          .setDialogTitle(I18N.getText("CampaignPropertiesDialog.label.title"))
          .setCloseOperation(WindowConstants.HIDE_ON_CLOSE);

  public CampaignPropertiesDialog() {
    super(new CampaignPropertiesDialogView().getRootComponent());
    init();
    dialogFactory
        .setContent(this)
        .setButtonOrder(dialogFactory.getButtonOrder().replace("O", ""))
        .setOppositeButtonOrder("HO")
        .addButton(
            ButtonKind.OK,
            new AbstractAction(I18N.getText("Button.ok")) {
              @Override
              public void actionPerformed(ActionEvent event) {
                CampaignPropertiesDialog.this.accept();
              }
            })
        .setDefaultButton(ButtonKind.OK)
        .addButton(ButtonKind.CANCEL)
        .addButton(ButtonKind.IMPORT, importListener)
        .addButton(ButtonKind.EXPORT, exportListener)
        .addButton(
            getImportPredefinedButton(), importPredefinedButtonListener, ButtonPanel.OTHER_BUTTON)
        .addNonButton(getPredefinedPropertiesComboBox(), ButtonPanel.OTHER_BUTTON);
    configureActionLayout();
  }

  private void configureActionLayout() {
    var window = dialogFactory.getDialog();
    var footer = window.getButtonPanel();
    var content = window.getContentPane();
    var scrollPane = SwingUtilities.getAncestorOfClass(JScrollPane.class, this);
    var layout =
        new CampaignPropertiesButtonLayout(
            window.getButton(ButtonKind.IMPORT),
            window.getButton(ButtonKind.EXPORT),
            getImportPredefinedButton(),
            getPredefinedPropertiesComboBox(),
            window.getOKButton(),
            window.getCancelButton());
    footer.setLayout(layout);
    content.remove(scrollPane);
    content.remove(footer);
    content.setLayout(new BorderLayout());
    content.add(scrollPane, BorderLayout.CENTER);
    content.add(footer, BorderLayout.SOUTH);
  }

  public String showDialog() {
    return dialogFactory.displayWithReturnValue();
  }

  private void init() {
    setLayout(new GridLayout());
    replaceComponent("propertiesPanel", "tokenPropertiesPanel", tokenPropertiesPanel);
    tokenPropertiesPanel.prettify();

    tokenStatesController = new TokenStatesController(this);
    tokenBarController = new TokenBarController(this);
    tokenBarController.setNames(tokenStatesController.getNames());
    initPredefinedPropertiesComboBox();
    initHelp();
    initAddRepoButton();
    initDeleteRepoButton();
  }

  public JTextField getNewServerTextField() {
    return this.getTextField("newServer");
  }

  private void initHelp() {
    String[] helpText = generateHelpText();

    HyperlinkListener hyperLinkListener =
        e -> {
          if (e.getEventType() == HyperlinkEvent.EventType.ACTIVATED) {
            MapTool.showDocument(e.getURL().toString());
          }
        };

    JEditorPane sightHelp = getSightHelp();
    sightHelp.putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, Boolean.TRUE);
    sightHelp.addHyperlinkListener(hyperLinkListener);
    sightHelp.setText(helpText[0]);
    sightHelp.setCaretPosition(0);

    JEditorPane lightHelp = getLightHelp();
    lightHelp.putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, Boolean.TRUE);
    lightHelp.addHyperlinkListener(hyperLinkListener);
    lightHelp.setText(helpText[1]);
    lightHelp.setCaretPosition(0);

    JEditorPane auraHelp = getAuraHelp();
    auraHelp.putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, Boolean.TRUE);
    auraHelp.addHyperlinkListener(hyperLinkListener);
    auraHelp.setText(helpText[2]);
    auraHelp.setCaretPosition(0);

    JEditorPane haloHelp = getHaloHelp();
    haloHelp.putClientProperty(JEditorPane.HONOR_DISPLAY_PROPERTIES, Boolean.TRUE);
    haloHelp.addHyperlinkListener(hyperLinkListener);
    haloHelp.setText(helpText[3]);
    haloHelp.setCaretPosition(0);
  }

  private void initAddRepoButton() {
    JButton button = (JButton) this.getButton("addRepoButton");
    button.addActionListener(
        e -> {
          String newRepo = getNewServerTextField().getText();
          if (newRepo == null || newRepo.isEmpty()) {
            return;
          }
          ((DefaultListModel) getRepositoryList().getModel()).addElement(newRepo);
        });
  }

  public void initDeleteRepoButton() {
    JButton button = (JButton) this.getButton("deleteRepoButton");
    button.addActionListener(
        e -> {
          int[] selectedRows = getRepositoryList().getSelectedIndices();
          Arrays.sort(selectedRows);
          for (int i = selectedRows.length - 1; i >= 0; i--) {
            ((DefaultListModel) getRepositoryList().getModel()).remove(selectedRows[i]);
          }
        });
  }

  private void accept() {
    if (!finishTokenPropertyEdits()) {
      return;
    }
    try {
      var parsed = parseSettings();
      MapTool.getFrame()
          .showFilledGlassPane(
              new StaticMessageDialog("campaignPropertiesDialog.tokenTypeNameRename"));
      try {
        tokenPropertiesPanel.getRenameTypes().forEach((o, n) -> campaign.renameTokenTypes(o, n));
      } finally {
        MapTool.getFrame().hideGlassPane();
      }
      copyUIToCampaign(campaign, parsed);
      // Lookup tables participate in imports but have no editor in this dialog.
      importedTables.forEach(
          name -> campaign.getLookupTableMap().put(name, draft.getLookupTableMap().get(name)));
      campaign
          .getTokenStatesMap()
          .values()
          .forEach(state -> MapToolUtil.uploadAssetIds(state.getAssetIds()));
      campaign
          .getTokenBarsMap()
          .values()
          .forEach(bar -> MapToolUtil.uploadAssetIds(bar.getAssetIds()));
      refreshRenderer();
      AssetManager.updateRepositoryList();
      dialogFactory.setDialogResult(GenericDialog.AFFIRM).closeDialog();

    } catch (IllegalArgumentException iae) {
      MapTool.showError(iae.getMessage());
    }
  }

  private boolean finishTokenPropertyEdits() {
    if (tokenPropertiesPanel.finishEditing()) {
      return true;
    }
    var tabs =
        (JTabbedPane) SwingUtilities.getAncestorOfClass(JTabbedPane.class, tokenPropertiesPanel);
    tabs.setSelectedComponent(getComponent("propertiesPanel"));
    return false;
  }

  public void setCampaign(Campaign campaign) {
    this.campaign = campaign;
    importedTables.clear();
    var properties = campaign.getCampaignProperties();
    // The campaign copy owns its containers, but shares definitions and lookup entries.
    properties.getTokenTypeMap().values().forEach(rows -> rows.replaceAll(TokenProperty::new));
    properties
        .getLookupTableMap()
        .replaceAll(
            (name, table) -> {
              var copy = new LookupTable(table);
              copy.clearEntries();
              for (var entry : table.getEntryList()) {
                copy.addEntry(entry.getMin(), entry.getMax(), entry.getValue(), entry.getImageId())
                    .setPicked(entry.getPicked());
              }
              return copy;
            });
    draft.replaceCampaignProperties(properties);
    copyCampaignToUI(properties);
    initialOtherTabs = otherTabValues();
  }

  // Compare editor text directly so declining an import never requires parsing an unfinished edit.
  private List<?> otherTabValues() {
    return List.of(
        getSightPanel().getText(),
        getLightPanel().getText(),
        getAuraPanel().getText(),
        getHaloPanel().getText(),
        listValues(getRepositoryList()),
        listValues(getList(TokenStatesController.STATES)).stream()
            .map(state -> ((BooleanTokenOverlay) state).toDto())
            .toList(),
        listValues(getList(TokenBarController.BARS)).stream()
            .map(bar -> ((BarTokenOverlay) bar).toDto())
            .toList());
  }

  private static List<?> listValues(JList<?> list) {
    return Collections.list(((DefaultListModel<?>) list.getModel()).elements());
  }

  private void copyCampaignToUI(CampaignProperties campaignProperties) {

    tokenPropertiesPanel.copyCampaignToUI(campaignProperties);
    updateRepositoryList(campaignProperties);

    String sightText = new SightSyntax().stringify(campaignProperties.getSightTypes());
    getSightPanel().setText(sightText);
    getSightPanel().setCaretPosition(0);

    // Separate auras from lights before populating fields.
    CategorizedLights lightSources = new CategorizedLights();
    CategorizedLights auras = new CategorizedLights();

    for (var category : campaignProperties.getLightSources().getCategories()) {
      for (var source : category.lights()) {
        CategorizedLights targetMap =
            switch (source.getType()) {
              case NORMAL -> lightSources;
              case AURA -> auras;
            };
        targetMap.addToCategory(category.name(), source);
      }
    }

    String lightText = new LightSyntax().stringifyCategorizedLights(lightSources);
    getLightPanel().setText(lightText);
    getLightPanel().setCaretPosition(0);

    String auraText = new AuraSyntax().stringifyCategorizedAuras(auras);
    getAuraPanel().setText(auraText);
    getAuraPanel().setCaretPosition(0);

    String haloText =
        new HaloSyntax().stringifyCategorizedHalos(campaignProperties.getCategorizedHalos());
    getHaloPanel().setText(haloText);
    getHaloPanel().setCaretPosition(0);

    tokenStatesController.copyCampaignToUI(campaignProperties);
    tokenBarController.copyCampaignToUI(campaignProperties);
  }

  private void updateRepositoryList(CampaignProperties properties) {
    DefaultListModel model = new DefaultListModel();
    for (String repo : properties.getRemoteRepositoryList()) {
      model.addElement(repo);
    }
    getRepositoryList().setModel(model);
  }

  public JList getRepositoryList() {
    return this.getList("repoList");
  }

  private record ParsedSettings(CategorizedLights lights, CategorizedHalos halos, Sights sights) {}

  private ParsedSettings parseSettings() {
    CategorizedLights existingLightSources = draft.getLightSources();

    CategorizedLights lights =
        new LightSyntax().parseCategorizedLights(getLightPanel().getText(), existingLightSources);
    CategorizedLights auras =
        new AuraSyntax().parseCategorizedAuras(getAuraPanel().getText(), existingLightSources);
    lights.addAll(auras);

    CategorizedHalos oldCategorizedHalos = draft.getCategorizedHalos();
    CategorizedHalos halos =
        new HaloSyntax().parseCategorizedHalos(getHaloPanel().getText(), oldCategorizedHalos);
    return new ParsedSettings(lights, halos, new SightSyntax().parse(getSightPanel().getText()));
  }

  private void copyUIToCampaign(Campaign campaign, ParsedSettings parsed) {
    tokenPropertiesPanel.copyUIToCampaign(campaign);

    campaign.getRemoteRepositoryList().clear();
    for (int i = 0; i < getRepositoryList().getModel().getSize(); i++) {
      String repo = (String) getRepositoryList().getModel().getElementAt(i);
      campaign.getRemoteRepositoryList().add(repo);
    }

    campaign.setLightSources(parsed.lights());
    campaign.setCategorizedHalos(parsed.halos());
    campaign.setSightTypes(parsed.sights());

    tokenStatesController.copyUIToCampaign(campaign);
    tokenBarController.copyUIToCampaign(campaign);
  }

  private void refreshRenderer() {
    ZoneRenderer zr = MapTool.getFrame().getCurrentZoneRenderer();
    if (zr != null) {
      zr.getZoneView().flush();
      zr.flushFog();
      zr.flushLight();
      MapTool.getFrame().refresh();
    }
  }

  private final JButton importPredefined =
      new JButton(I18N.getText("CampaignPropertiesDialog.button.importPredefined"));

  public JButton getImportPredefinedButton() {
    return importPredefined;
  }

  JComboBox<String> predefinedPropertiesComboBox = new JComboBox<>();

  public JComboBox<String> getPredefinedPropertiesComboBox() {
    return predefinedPropertiesComboBox;
  }

  private final ActionListener importListener =
      e -> {
        JFileChooser chooser = MapTool.getFrame().getLoadPropsFileChooser();

        if (chooser.showOpenDialog(MapTool.getFrame()) != JFileChooser.APPROVE_OPTION) return;

        final File selectedFile = chooser.getSelectedFile();
        EventQueue.invokeLater(() -> importProperties(selectedFile));
      };

  private void importProperties(File file) {
    CampaignProperties properties = PersistenceUtil.loadCampaignProperties(file);
    if (properties == null
        || ((tokenPropertiesPanel.hasPendingDefinitionEdits(campaign)
                || !initialOtherTabs.equals(otherTabValues()))
            && !MapTool.confirm("campaignPropertiesText.confirmImport"))) {
      return;
    }
    if (!finishTokenPropertyEdits()) return;
    try {
      copyUIToCampaign(draft, parseSettings());
    } catch (IllegalArgumentException iae) {
      MapTool.showError(iae.getMessage());
      return;
    }
    draft.mergeCampaignProperties(properties);
    importedTables.addAll(properties.getLookupTableMap().keySet());
    var merged = draft.getCampaignProperties();
    // The merge combines repository URLs in the import object. Keep them in the dialog draft.
    merged.setRemoteRepositoryList(properties.getRemoteRepositoryList());
    var renames = new HashMap<>(tokenPropertiesPanel.getRenameTypes());
    copyCampaignToUI(merged);
    tokenPropertiesPanel.getRenameTypes().putAll(renames);
  }

  private final ActionListener exportListener =
      e -> {
        JFileChooser fileChooser = MapTool.getFrame().getSaveCampaignPropsFileChooser();

        boolean tryAgain = true;
        while (tryAgain) {
          if (fileChooser.showSaveDialog(MapTool.getFrame()) != JFileChooser.APPROVE_OPTION) {
            return;
          }
          var installDir = AppUtil.getInstallDirectory().toAbsolutePath();
          var saveDir = fileChooser.getSelectedFile().toPath().getParent().toAbsolutePath();
          if (saveDir.startsWith(installDir)) {
            MapTool.showWarning("msg.warning.savePropToInstallDir");
          } else {
            tryAgain = false;
          }
        }

        File selectedFile = fileChooser.getSelectedFile();
        if (selectedFile.exists()) {
          if (selectedFile.getName().endsWith(".rpgame")) {
            if (!MapTool.confirm("Import into game settings file?")) {
              return;
            }
          } else if (!MapTool.confirm("Overwrite existing file?")) {
            return;
          }
        }
        if (!finishTokenPropertyEdits()) {
          return;
        }
        try {
          copyUIToCampaign(draft, parseSettings());
          if (selectedFile.getName().endsWith(".mtprops")) {
            PersistenceUtil.saveCampaignProperties(draft, selectedFile);
            MapTool.showInformation("Properties Saved.");
          } else {
            MapTool.showMessage(
                "CampaignPropertiesDialog.export.message",
                "msg.title.exportProperties",
                JOptionPane.INFORMATION_MESSAGE);
            CampaignPropertiesDto campaignPropertiesDto = draft.getCampaignProperties().toDto();
            try (FileOutputStream fos = new FileOutputStream(selectedFile)) {
              fos.write(JsonFormat.printer().print(campaignPropertiesDto).getBytes());
            }
          }

        } catch (IOException ioe) {
          MapTool.showError("Could not save properties: ", ioe);
        } catch (IllegalArgumentException iae) {
          MapTool.showError(iae.getMessage());
        }
      };

  private final ActionListener importPredefinedButtonListener =
      new ActionListener() {

        private File getSelectedPropertyFile() {
          String property = (String) getPredefinedPropertiesComboBox().getSelectedItem();
          return new File(
              AppConstants.CAMPAIGN_PROPERTIES_DIR,
              property + AppConstants.CAMPAIGN_PROPERTIES_FILE_EXTENSION);
        }

        @Override
        public void actionPerformed(ActionEvent e) {
          File selectedFile = getSelectedPropertyFile();
          EventQueue.invokeLater(() -> importProperties(selectedFile));
        }
      };

  private void initPredefinedPropertiesComboBox() {
    DefaultComboBoxModel<String> model = new DefaultComboBoxModel<>();
    for (File f : getPredefinedProperty()) {
      model.addElement(FileUtil.getNameWithoutExtension(f));
    }
    getPredefinedPropertiesComboBox().setModel(model);
  }

  private List<File> getPredefinedProperty() {
    File[] result = getPredefinedPropertyFiles(AppConstants.CAMPAIGN_PROPERTIES_DIR);
    if (result == null) {
      return Collections.emptyList();
    }
    return Arrays.asList(result);
  }

  protected File[] getPredefinedPropertyFiles(File propertyDir) {
    return propertyDir.listFiles(AppConstants.CAMPAIGN_PROPERTIES_FILE_FILTER);
  }

  /**
   * Fetches all the translations necessary to construct the sight and light help text
   *
   * @return Map of keys to translations
   */
  private Map<String, String> createSightLightHaloHelpTextMap() {
    Map<String, String> parameters = new HashMap<>();
    /* cell formatting string */
    parameters.put("alignCellCenter", " align=center");
    /* Useful words and phrases */
    parameters.put("phraseMultipleEntriesAllowed", I18N.getText("phrase.multipleEntriesAllowed"));
    parameters.put("mapVisionDistance", I18N.getText("sight.default.distance"));

    /* Build list of useful words and phrases */
    List<String> helpKeys = I18N.getMatchingKeys(Pattern.compile("^word."));
    helpKeys.addAll(I18N.getMatchingKeys(Pattern.compile("^option.type.")));
    /* example text */
    helpKeys.addAll(I18N.getMatchingKeys(Pattern.compile("^sight.example.")));
    helpKeys.addAll(I18N.getMatchingKeys(Pattern.compile("^light.example.")));
    helpKeys.addAll(I18N.getMatchingKeys(Pattern.compile("^auras.example.")));
    helpKeys.addAll(I18N.getMatchingKeys(Pattern.compile("^halos.example.")));

    /* Generate parameter map from list */
    for (String key : helpKeys) {
      parameters.putIfAbsent(
          uncapitalize(capitalize(key, '.').replace(".", "")), I18N.getText(key));
    }

    /* Parameterised strings - need to be done individually */
    parameters.put(
        "wikiLinkReferral",
        I18N.getText(
            "sightLight.wikiLinkReferral",
            "<a href=\"https://wiki.rptools.info/index.php/Introduction_to_Lights_and_Sights\">https://wiki.rptools.info/index.php/Introduction_to_Lights_and_Sights</a>"));
    parameters.put(
        "wikiLinkReferralHalos",
        I18N.getText(
            "sightLight.wikiLinkReferral.halos",
            "<a href=\"https://wiki.rptools.info/index.php/Introduction_to_Halos\">https://wiki.rptools.info/index.php/Introduction_to_Halos</a>"));

    var optionShapeDescription =
        I18N.getText(
            "sightLight.optionDescription.shape",
            "<code>beam</code>",
            "<code>circle</code>",
            "<code>cone</code>",
            "<code>grid</code>",
            "<code>hex</code>",
            "<code>square</code>");
    if (MapTool.getLanguage().toLowerCase(Locale.ROOT).startsWith("en")) {
      /* remove translated version of words for English locales. */
      optionShapeDescription = optionShapeDescription.replaceAll("\\s*[(][^)]+[)]", "");
    }
    parameters.put("optionDescriptionShape", optionShapeDescription);

    var optionShapeDescriptionHalos =
        I18N.getText(
            "sightLight.optionDescription.halos.shape",
            "<code>CIRCLE</code>",
            "<code>ARC</code>",
            "<code>CHORD</code>",
            "<code>PIE</code>",
            "<code>TRIANGLE</code>",
            "<code>SQUARE</code>",
            "<code>POLYGON</code>",
            "<code>STAR</code>",
            "<code>GRID</code>",
            "<code>FOOTPRINT</code>",
            "<code>TOKEN</code>",
            "<code>OUTLINE</code>",
            "<code>MBL</code>",
            "<code>VBLCOVER</code>",
            "<code>VBLHILL</code>",
            "<code>VBLPIT</code>",
            "<code>VBLWALL</code>");
    if (MapTool.getLanguage().toLowerCase(Locale.ROOT).startsWith("en")) {
      /* remove translated version of words for English locales. */
      optionShapeDescriptionHalos = optionShapeDescriptionHalos.replaceAll("\\s*[(][^)]+[)]", "");
    }
    parameters.put("optionDescriptionShapeHalos", optionShapeDescriptionHalos);

    parameters.put(
        "optionDescriptionPersonalLightComponentColor",
        I18N.getText("sightLight.optionDescription.personalLight.component.color", "#rrggbb"));
    parameters.put(
        "optionDescriptionAuraRestriction",
        I18N.getText(
            "sightLight.optionDescription.auraRestriction",
            "<code>gm</code>",
            "<code>owner</code>"));
    parameters.put(
        "optionDescriptionRestrictionHalos",
        I18N.getText(
            "sightLight.optionDescription.halos.restriction",
            "<code>GM</code>",
            "<code>OWNER</code>"));
    parameters.put(
        "optionDescriptionDefaultWidthHalos",
        I18N.getText("action.preferences") + " " + I18N.getText("Preferences.label.halo.width"));
    parameters.put(
        "structureListItemGroupNameHalos",
        I18N.getText(
            "sightLight.structure.listItem.groupName", I18N.getText("token.popup.menu.halos")));

    /* everything else */
    helpKeys = I18N.getMatchingKeys("sightLight");
    for (String key : helpKeys) {
      parameters.putIfAbsent(
          uncapitalize(
              capitalize(key, new char[] {'.'}).replace("SightLight", "").replace(".", "")),
          I18N.getText(key));
    }
    return parameters;
  }

  /**
   * Creates HTML for both sight and light help
   *
   * @return String[]
   */
  private String[] generateHelpText() {
    Map<String, String> parameters = createSightLightHaloHelpTextMap();
    /* html building blocks */
    String wikiLink = "<font size=4>${wikiLinkReferral}</font><br>";
    String wikiLinkHalos = "<font size=4>${wikiLinkReferralHalos}</font><br>";
    String structureListStart =
        """
            <h1>${subheadingStructure}</h1>
            <ul compact>
            <li>${structureListItemLines}</li>
            <li>${structureListItemDefaults}</li>
            <li>${structureListItemComments}</li>
            <li>${structureListItemLetterCase}</li>
            """;
    String structureListSight =
        """
            <li>${structureListItemMeasurement}</li>
            """;
    String structureListLight =
        """
            <li>${structureListItemMeasurement}</li>
            <li>${structureListItemMultipleLights}<sup>1</sup></li>
            <li>${structureListItemGroupName}</li>
            <li>${structureListItemGroupedNames}</li>
            <li>${structureListItemGroups}</li>
            <li>${structureListItemSorting}</li>
            """;
    String structureListAuras =
        """
            <li>${structureListItemMeasurement}</li>
            <li>${structureListItemMultipleAuras}<sup>1</sup></li>
            <li>${structureListItemGroupName}</li>
            <li>${structureListItemGroupedNames}</li>
            <li>${structureListItemGroups}</li>
            <li>${structureListItemSorting}</li>
            """;
    String structureListHalos =
        """
            <li>${structureListItemMultipleHalos}<sup>1</sup></li>
            <li>${structureListItemGroupNameHalos}</li>
            <li>${structureListItemGroupedNames}</li>
            <li>${structureListItemGroups}</li>
            <li>${structureListItemSorting}</li>
            """;
    String structureListClose = "</ul>";
    String syntaxHeading = "<h1>${subheadingDefinitionSyntax}</h1>";
    String syntaxSight =
        """
           <pre><font size="3">
           [ ${syntaxLabelName} ] <b>:</b> [ ${optionLabelShape} [ arc= ] [ width= ] [ offset= ]] [ distance= ] [ scale ] [ ${optionLabelMagnifier} ] ([ ${optionLabelPersonalLight} ])...<sup>1</sup>
           </font></pre>
           """;
    String syntaxLight =
        """
            <pre><font size="3">
            ${syntaxLabelGroupName}
            -------
            [ ${syntaxLabelName} ] : [ scale ] [ ignores-vbl ] ([ ${optionLabelShape} [ arc= ] [ width= ] [ offset= ]] [ ${optionLabelRange}|${optionLabelColor}|${optionLabelLumens} ])...<sup>1</sup>
            </font></pre>
            """;
    String syntaxAuras =
        """
            <pre><font size="3">
           ${syntaxLabelGroupName}
           -------
           [ ${syntaxLabelName} ] : [ scale ] [ ignores-vbl ] ([ ${optionLabelRestriction} ] [ ${optionLabelShape} [ arc= ] [ width= ] [ offset= ]] [ ${optionLabelRange}|${optionLabelColor} ])...<sup>1</sup>
           </font></pre>
           """;
    String syntaxHalos =
        """
           <pre><font size="3">
           ${syntaxLabelGroupName}
           -------
           [ ${syntaxLabelName} ] : [ facing ] [ inner ] [ scale ] [ ${optionLabelRestriction} ] ( [ fill ] [ flipH ] [ flipV ] [ ${optionLabelShape} [ angle= ] [ offset= ] [ rotate= ] [ scaleX= ] [ scaleY= ] [vertices= ] [ mini= ] [miniStart= ] [miniStop= ] [miniRotate= ] [miniSpin= ] [ ${optionLabelHalosWidth}|${optionLabelColor}|${optionLabelHalosDashPattern} ])...<sup>1</sup>
           </font></pre>
           """;
    /*
     * Tabular options presentation
     * Columns are; Option Name, Option Type, Description, Default Value, Example
     */
    String optionsTableStart =
        """
            <h2>${syntaxLabelOptions}</h2>
            <table border=1 cellpadding=3 cellspacing=0>
            <tr>
              <th>${columnHeadingOption}</th>
              <th>${columnHeadingOptionType}</th>
              <th>${columnHeadingOptionDescription}</th>
              <th>${columnHeadingOptionDefaultValue}</th>
              <th>${wordExample}</th>
            </tr>
            <tr>
              <th>${syntaxLabelName}</th>
              <td${alignCellCenter}>${wordString}</td>
              <td>${optionDescriptionName}</td>
              <td${alignCellCenter}>&mdash;</td>
              <td${alignCellCenter}>Torch</td>
            </tr>
            <tr>
              <th>${optionLabelShape}</th>
              <td${alignCellCenter}>${optionTypeKeyword}</td>
              <td>${optionDescriptionShape} ${phraseMultipleEntriesAllowed}<sup>2</sup></td>
              <td${alignCellCenter}><code>circle</code></td>
              <td${alignCellCenter}><code>cone</code></td>
            </tr>
            <tr>
              <th><code>arc=</code></th>
              <td${alignCellCenter}>${optionTypeKeyEqualsValue} (${wordInteger})</td>
              <td>${optionDescriptionArc}</td>
              <td${alignCellCenter}>${wordUnused}</td>
              <td${alignCellCenter}><code>arc=120</code></td>
            </tr>
            <tr>
              <th><code>width=</code></th>
              <td${alignCellCenter}>${optionTypeKeyEqualsValue}</td>
              <td>${optionDescriptionWidth}</td>
              <td${alignCellCenter}>${wordUnused}</td>
              <td${alignCellCenter}><code>width=0.4</code></td>
            </tr>
            <tr>
              <th><code>offset=</code></th>
              <td${alignCellCenter}>${optionTypeKeyEqualsValue} (${wordInteger})</td>
              <td>${optionDescriptionOffset1} ${optionDescriptionOffset2}</td>
              <td${alignCellCenter}>${wordUnused}</td>
              <td${alignCellCenter}><code>offset=140</code></td>
            </tr>
            """;
    String optionsTableLightRows =
        """
            <tr>
              <th><code>scale</code></th>
              <td${alignCellCenter}>${optionTypeKeyword}</td>
              <td>${optionDescriptionScale}</td>
              <td${alignCellCenter}>${wordUnused}</td>
              <td${alignCellCenter}><code>scale</code></td>
            </tr>
            <tr>
              <th><code>ignores-vbl</code></th>
              <td${alignCellCenter}>${optionTypeKeyword}</td>
              <td>${optionDescriptionIgnoresVBL}</td>
              <td${alignCellCenter}>${wordUnused}</td>
              <td${alignCellCenter}><code>ignores-vbl</code></td>
            </tr>
            <tr>
              <th>${optionLabelRange}</th>
              <td${alignCellCenter}>${optionTypeSpecial} (${wordString})</td>
              <td>${optionDescriptionLightComponents} ${phraseMultipleEntriesAllowed}<sup>3</sup></td>
              <td${alignCellCenter}>${wordUnused}</td>
              <td${alignCellCenter}><code>30#afafaa+100</code></td>
            </tr>
            <tr>
              <th></th>
              <th>${columnHeadingOptionComponent}</th>
              <th>${wordSyntax}&nbsp;&#10233;&nbsp; 00|#rrggbb|+y&nbsp;&nbsp;(${optionLabelRange}|${optionLabelColor}|${optionLabelLumens})</th>
              <td></td>
              <td></td>
            </tr>
            <tr>
              <th></th>
              <th>${optionLabelRange}</th>
              <td>${optionDescriptionRange}</td>
              <td></td>
              <td${alignCellCenter}><code>30</code></td>
            </tr>
            <tr>
              <th></th>
              <th>${optionLabelColor}</th>
              <td><i>[${wordOptional}]</i>&nbsp;${optionDescriptionPersonalLightComponentColor}</td>
              <td>${wordUnused}</td>
              <td${alignCellCenter}><code>#afafaa</code></td>
            </tr>
            <tr>
              <th></th>
              <th>${optionLabelLumens}</th>
              <td><i>[${wordOptional}]</i>&nbsp;${optionDescriptionPersonalLightComponentLumens}<sup>4</sup></td>
              <td${alignCellCenter}><code>+100</code></td>
              <td${alignCellCenter}><code>+100</code></td>
            </tr>
            """;
    String optionsTableAurasRows =
        """
                <tr>
                  <th><code>scale</code></th>
                  <td${alignCellCenter}>${optionTypeKeyword}</td>
                  <td>${optionDescriptionScale}</td>
                  <td${alignCellCenter}>${wordUnused}</td>
                  <td${alignCellCenter}><code>scale</code></td>
                </tr>
                <tr>
                  <th><code>ignores-vbl</code></th>
                  <td${alignCellCenter}>${optionTypeKeyword}</td>
                  <td>${optionDescriptionIgnoresVBL}</td>
                  <td${alignCellCenter}>${wordUnused}</td>
                  <td${alignCellCenter}><code>ignores-vbl</code></td>
                </tr>
                <tr>
                  <th>${optionLabelRestriction}</th>
                  <td${alignCellCenter}>${optionTypeKeyword}</td>
                  <td>${optionDescriptionAuraRestriction}</td>
                  <td${alignCellCenter}>${wordUnused}</td>
                  <td${alignCellCenter}><code>owner</code></td>
                </tr>
                <tr>
                  <th>${optionLabelRange}</th>
                  <td${alignCellCenter}>${optionTypeSpecial} (${wordString})</td>
                  <td>${optionDescriptionLightComponents} ${phraseMultipleEntriesAllowed}<sup>3</sup></td>
                  <td${alignCellCenter}>${wordUnused}</td>
                  <td${alignCellCenter}><code>30#afafaa</code></td>
                </tr>
                <tr>
                  <th></th>
                  <th>${columnHeadingOptionComponent}</th>
                  <th>${wordSyntax}&nbsp;&#10233;&nbsp; 00|#rrggbb|&nbsp;&nbsp;(${optionLabelRange}|${optionLabelColor})</th>
                  <td></td>
                  <td></td>
                </tr>
                <tr>
                  <th></th>
                  <th>${optionLabelRange}</th>
                  <td>${optionDescriptionRange}</td>
                  <td></td>
                  <td${alignCellCenter}><code>30</code></td>
                </tr>
                <tr>
                  <th></th>
                  <th>${optionLabelColor}</th>
                  <td><i>[${wordOptional}]</i>&nbsp;${optionDescriptionPersonalLightComponentColor}</td>
                  <td>${wordUnused}</td>
                  <td${alignCellCenter}><code>#afafaa</code></td>
                </tr>
                """;
    String optionsTableSightRows =
        """
            <tr>
              <th><code>distance=</code></th>
              <td${alignCellCenter}>${optionTypeKeyEqualsValue}</td>
              <td>${optionDescriptionDistance}</td>
              <td${alignCellCenter}>${mapVisionDistance}</td>
              <td${alignCellCenter}><code>distance=120</code></td>
            </tr>
            <tr>
              <th><code>scale</code></th>
              <td${alignCellCenter}>${optionTypeKeyword}</td>
              <td>${optionDescriptionScale}</td>
              <td${alignCellCenter}>${wordUnused}</td>
              <td${alignCellCenter}><code>scale</code></td>
            </tr>
            <tr>
              <th>${optionLabelMagnifier}</th>
              <td${alignCellCenter}>${optionTypePrefixedValue}</td>
              <td><i>[ x0.0 ]</i> ${optionDescriptionMagnifier}</td>
              <td${alignCellCenter}><code>x1</code></td>
              <td${alignCellCenter}><code>x2.5</code></td>
            </tr>
            <tr>
              <th>${optionLabelPersonalLight}</th>
              <td${alignCellCenter}>${optionTypeSpecial} (${wordString})</td>
              <td>${optionDescriptionPersonalLight} ${phraseMultipleEntriesAllowed}<sup>3</sup></td>
              <td${alignCellCenter}>${wordUnused}</td>
              <td${alignCellCenter}><code>r30#afafaa+100</code></td>
            </tr>
            <tr>
              <th></th>
              <th>${columnHeadingOptionComponent}</th>
              <th>${wordSyntax}&nbsp;&#10233;&nbsp;r00|#rrggbb|+y&nbsp;&nbsp;(${optionLabelRange}|${optionLabelColor}|${optionLabelLumens})</th>
              <td></td>
              <td></td>
            </tr>
            <tr>
              <th></th>
              <th>${optionLabelRange}</th>
              <td><i>[${optionTypePrefixedValue} "r"]</i> ${optionDescriptionPersonalLightComponentRange}</td>
              <td></td>
              <td${alignCellCenter}><code>r30</code></td>
            </tr>
            <tr>
              <th></th>
              <th>${optionLabelColor}</th>
              <td><i>[${wordOptional}]</i>&nbsp;${optionDescriptionPersonalLightComponentColor}</td>
              <td>${wordUnused}</td>
              <td${alignCellCenter}><code>#afafaa</code></td>
            </tr>
            <tr>
              <th></th>
              <th>${optionLabelLumens}</th>
              <td><i>[${wordOptional}]</i>&nbsp;${optionDescriptionPersonalLightComponentLumens}<sup>4</sup></td>
              <td${alignCellCenter}><code>+100</code></td>
              <td${alignCellCenter}><code>+100</code></td>
            </tr>
            """;
    String optionsTableHalosRows =
        """
                <h2>${syntaxLabelOptions}</h2>
                <table border=1 cellpadding=3 cellspacing=0>
                <tr>
                  <th>${columnHeadingOption}</th>
                  <th>${columnHeadingOptionType}</th>
                  <th>${columnHeadingOptionDescription}</th>
                  <th>${phraseMultipleEntriesAllowed}</th>
                  <th>${columnHeadingOptionDefaultValue}</th>
                  <th>${wordExample}</th>
                </tr>
                <tr>
                  <th>${syntaxLabelName}</th>
                  <td${alignCellCenter}>${wordString}</td>
                  <td>${optionDescriptionName}</td>
                  <td></td>
                  <td${alignCellCenter}>&mdash;</td>
                  <td${alignCellCenter}>Target</td>
                </tr>
                <tr>
                  <th><code>facing</code></th>
                  <td${alignCellCenter}>${optionTypeKeyword}</td>
                  <td>${optionDescriptionHalosFacing}</td>
                  <td>${wordNo}</td>
                  <td${alignCellCenter}>${wordUnused}</td>
                  <td${alignCellCenter}><code>FACING</code></td>
                </tr>
                <tr>
                  <th><code>inner</code></th>
                  <td${alignCellCenter}>${optionTypeKeyword}</td>
                  <td>${optionDescriptionHalosInner}</td>
                  <td>${wordNo}</td>
                  <td${alignCellCenter}>${wordUnused}</td>
                  <td${alignCellCenter}><code>INNER</code></td>
                </tr>
                <tr>
                  <th><code>scale</code></th>
                  <td${alignCellCenter}>${optionTypeKeyword}</td>
                  <td>${optionDescriptionHalosScale}</td>
                  <td>${wordNo}</td>
                  <td${alignCellCenter}>${wordUnused}</td>
                  <td${alignCellCenter}><code>SCALE</code></td>
                </tr>
                <tr>
                  <th>${optionLabelRestriction}</th>
                  <td${alignCellCenter}>${optionTypeKeyword}</td>
                  <td>${optionDescriptionRestrictionHalos}</td>
                  <td>${wordNo}</td>
                  <td${alignCellCenter}>${wordUnused}</td>
                  <td${alignCellCenter}><code>GM</code></td>
                </tr>
                <tr>
                  <th><code>fill</code></th>
                  <td${alignCellCenter}>${optionTypeKeyword}</td>
                  <td>${optionDescriptionHalosFill}</td>
                  <td>${wordNo}</td>
                  <td${alignCellCenter}>${wordUnused}</td>
                  <td${alignCellCenter}><code>FILL</code></td>
                </tr>
                <tr>
                  <th><code>flipH</code></th>
                  <td${alignCellCenter}>${optionTypeKeyword}</td>
                  <td>${optionDescriptionHalosFlipH}</td>
                  <td>${wordNo}</td>
                  <td${alignCellCenter}>${wordUnused}</td>
                  <td${alignCellCenter}><code>FLIPH</code></td>
                </tr>
                <tr>
                  <th><code>flipV</code></th>
                  <td${alignCellCenter}>${optionTypeKeyword}</td>
                  <td>${optionDescriptionHalosFlipV} </td>
                  <td>${wordNo}</td>
                  <td${alignCellCenter}>${wordUnused}</td>
                  <td${alignCellCenter}><code>FLIPV</code></td>
                </tr>
                <tr>
                  <th>${optionLabelShape}<sup>2</sup></th>
                  <td${alignCellCenter}>${optionTypeKeyword}</td>
                  <td>${optionDescriptionShapeHalos}</td>
                  <td>${wordYes} <sup>3</sup></td>
                  <td${alignCellCenter}><code>grid</code></td>
                  <td${alignCellCenter}><code>circles</code></td>
                </tr>
                <tr>
                  <th><code>angle=</code></th>
                  <td${alignCellCenter}>${optionTypeKeyEqualsValue}</td>
                  <td>${optionDescriptionHalosAngle}</td>
                  <td>${wordYes} <sup>3</sup></td>
                  <td${alignCellCenter}>${wordUnused}</td>
                  <td${alignCellCenter}><code>angle=30</code></td>
                </tr>
                <tr>
                  <th><code>offset=</code></th>
                  <td${alignCellCenter}>${optionTypeKeyEqualsValue}</td>
                  <td>${optionDescriptionHalosOffset}</td>
                  <td>${wordYes} <sup>3</sup></td>
                  <td${alignCellCenter}>${wordUnused}</td>
                  <td${alignCellCenter}><code>offset=5.5</code></td>
                </tr>
                <tr>
                  <th><code>rotate=</code></th>
                  <td${alignCellCenter}>${optionTypeKeyEqualsValue}</td>
                  <td>${optionDescriptionHalosRotate}</td>
                  <td>${wordYes} <sup>3</sup></td>
                  <td${alignCellCenter}>${wordUnused}</td>
                  <td${alignCellCenter}><code>rotate=45</code></td>
                </tr>
                <tr>
                  <th><code>scaleX=</code></th>
                  <td${alignCellCenter}>${optionTypeKeyEqualsValue}</td>
                  <td>${optionDescriptionHalosScaleX}</td>
                  <td>${wordYes} <sup>3</sup></td>
                  <td${alignCellCenter}>1 (${wordUnused})</td>
                  <td${alignCellCenter}><code>scaleX=1.5</code></td>
                </tr>
                <tr>
                  <th><code>scaleY=</code></th>
                  <td${alignCellCenter}>${optionTypeKeyEqualsValue}</td>
                  <td>${optionDescriptionHalosScaleY}</td>
                  <td>${wordYes} <sup>3</sup></td>
                  <td${alignCellCenter}>1 (${wordUnused})</td>
                  <td${alignCellCenter}><code>scaleY=0.5</code></td>
                </tr>
                <tr>
                  <th><code>vertices=</code></th>
                  <td${alignCellCenter}>${optionTypeKeyEqualsValue} (${wordInteger})</td>
                  <td>${optionDescriptionHalosVertices}</td>
                  <td>${wordYes} <sup>3</sup></td>
                  <td${alignCellCenter}>${wordUnused}</td>
                  <td${alignCellCenter}><code>points=5</code></td>
                </tr>
                <tr>
                  <th><code>mini=</code></th>
                  <td${alignCellCenter}>${optionTypeKeyEqualsValue}) (${wordInteger})</td>
                  <td>${optionDescriptionHalosMini}</td>
                  <td>${wordYes} <sup>3</sup></td>
                  <td${alignCellCenter}>${wordUnused}</td>
                  <td${alignCellCenter}><code>mini=5</code></td>
                </tr>
                <tr>
                  <th><code>miniStart=</code></th>
                  <td${alignCellCenter}>${optionTypeKeyEqualsValue}) (${wordInteger})</td>
                  <td>${optionDescriptionHalosMiniStart}</td>
                  <td>${wordYes} <sup>3</sup></td>
                  <td${alignCellCenter}>${wordUnused}</td>
                  <td${alignCellCenter}><code>miniStart=4</code></td>
                </tr>
                <tr>
                  <th><code>miniStop=</code></th>
                  <td${alignCellCenter}>${optionTypeKeyEqualsValue}) (${wordInteger})</td>
                  <td>${optionDescriptionHalosMiniStop}</td>
                  <td>${wordYes} <sup>3</sup></td>
                  <td${alignCellCenter}>${wordUnused}</td>
                  <td${alignCellCenter}><code>miniStop=9</code></td>
                </tr>
                <tr>
                  <th><code>miniRotate=</code></th>
                  <td${alignCellCenter}>${optionTypeKeyEqualsValue}</td>
                  <td>${optionDescriptionHalosMiniRotate}</td>
                  <td>${wordYes} <sup>3</sup></td>
                  <td${alignCellCenter}>${wordUnused}</td>
                  <td${alignCellCenter}><code>miniRotate=45</code></td>
                </tr>
                <tr>
                  <th><code>miniSpin=</code></th>
                  <td${alignCellCenter}>${optionTypeKeyEqualsValue}</td>
                  <td>${optionDescriptionHalosMiniSpin}</td>
                  <td>${wordYes} <sup>3</sup></td>
                  <td${alignCellCenter}>1 (${wordUnused})</td>
                  <td${alignCellCenter}><code>miniSpin=0</code></td>
                </tr>
                <!--
                  -- ******************* Halo Components *******************
                  -->
                <tr>
                  <th>${columnHeadingOptionComponent}</th>
                  <td${alignCellCenter}>${optionTypeSpecial} (${wordString})</td>
                  <th>${wordSyntax}&nbsp;&#10233;&nbsp;${optionLabelHalosWidth}|${optionLabelColor}|(${optionLabelHalosDashPattern})&nbsp;&#10233;&nbsp;0|#rrggbb|(n,m,...)</th>
                  <td>${wordYes} <sup>3</sup></td>
                  <td></td>
                  <td></td>
                </tr>
                <tr>
                  <th></th>
                  <th>${optionLabelHalosWidth}</th>
                  <td><i>[${wordOptional}]</i>&nbsp;${optionDescriptionHalosWidth}</td>
                  <td></td>
                  <td${alignCellCenter}>${optionDescriptionDefaultWidthHalos}</td>
                  <td${alignCellCenter}><code>10</code></td>
                </tr>
                <tr>
                  <th></th>
                  <th>${optionLabelHalosColor}</th>
                  <td>${optionDescriptionHalosColor}</td>
                  <td></td>
                  <td${alignCellCenter}>&mdash;</td>
                  <td${alignCellCenter}><code>#a1b2c3</code></td>
                </tr>
                <tr>
                  <th></th>
                  <th>${optionLabelHalosDashPattern}<sup>4</sup></th>
                  <td><i>[${wordOptional}]</i>&nbsp;${optionDescriptionHalosDashPattern}<sup>5</sup></td>
                  <td></td>
                  <td${alignCellCenter}>${wordUnused}</td>
                  <td${alignCellCenter}><code>(10,5,2,5)</code></td>
                </tr>
            """;
    String optionsTableEnd =
        """
            </table>
            """;
    String footnotesSight =
        """
            <ol>
            <li>${footnoteMultipleLights}</li>
            <li>${footnoteMultipleShapes1} ${footnoteMultipleShapes2}</li>
            <li>${footnoteMultipleRangeColourLumens}</li>
            <li>${footnoteLumensLine1}<br>${footnoteLumensLine2}</li>
            </ol>
            """;
    String footnotesLight =
        """
            <ol>
            <li>${footnoteMultipleLights}</li>
            <li>${footnoteMultipleShapes1} ${footnoteMultipleShapes2}</li>
            <li>${footnoteMultipleRangeColourLumens}</li>
            <li>${footnoteLumensLine1}<br>${footnoteLumensLine2}</li>
            </ol>
            """;
    String footnotesAuras =
        """
           <ol>
             <li>${footnoteMultipleLights}</li>
             <li>${footnoteMultipleShapes1} ${footnoteMultipleShapes2}</li>
             <li>${footnoteMultipleRangeColour}</li>
           </ol>
           """;
    String footnotesHalos =
        """
           <ol>
             <li>${footnoteMultipleLights}</li>
             <li>${footnoteHalosShapes1}</li>
             <li>${footnoteMultipleHalosShapes1} ${footnoteMultipleHalosShapes2}</li>
             <li>${footnoteHalosDashPattern1}</li>
             <li>${footnoteHalosDashPattern2} ${footnoteHalosDashPattern3}</li>
             </ol>
           """;
    String examplesHeading =
        """
            <hr>
            <h1>${wordExamples}</font></h1>
            """;
    String examplesSight =
        """
            <pre><font size="3">
            ${sightExampleNameNormal}: circle
            ${sightExampleNameDarkVision}: circle scale r60#000000+100
            ${sightExampleNameConeVision}: cone arc=60 distance=120
            ${sightExampleNameElfVision}: circle scale x3
            - ${sightExampleComment}
            ${sightExampleNameBlind}: r10000-1000
            </font></pre>
            <dl>
              <dt>${sightExampleNameNormal}</dt><dd>${sightExampleTextNormal}</dd>
              <dt>${sightExampleNameDarkVision}</dt><dd>${sightExampleTextDarkVision}</dd>
              <dt>${sightExampleNameConeVision}</dt><dd>${sightExampleTextConeVision}</dd>
              <dt>${sightExampleNameElfVision}</dt><dd>${sightExampleTextElfVision}</dd>
              <dt>${sightExampleNameBlind}</dt><dd>${sightExampleTextBlind}</dd>
            </dl>
            """;
    String examplesLight =
        """
            <pre><font size="3">
            ${lightExampleGroupName}
            ----
            - ${sightExampleComment}
            ${lightExampleNameLantern}:  circle 4#ffffaa cone arc=300 7.5#666600 circle 10#000000
            ${lightExampleNameStreetLight}:  cone arc=350 1 10.05#aaaaaa arc=230 10 22.05#444444 arc=220 22 30#000000
            </font></pre>
            <dl>
              <dt>${lightExampleNameLantern}</dt><dd>${lightExampleTextLantern}</dd>
              <dt>${lightExampleNameStreetLight}</dt><dd>${lightExampleTextStreetLight}</dd>
            </dl>
            """;
    String examplesAuras =
        """
           <pre><font size="3">
           ${aurasExampleGroupName}
           ----
           - ${sightExampleComment}
           ${aurasExampleNameGmRedSquare}: square GM 2.5#ff0000
           ${aurasExampleNameGmRed}: GM 7.5#ff0000
           ${aurasExampleNameOwner}: owner 7.5#00ff00
           ${aurasExampleNameAllPlayers}: 7.5#0000ff
           ${aurasExampleNameSideFields}: cone arc=90 12.5#6666ff offset=90  12.5#aadd00 offset=-90  12.5#aadd00 offset=180  12.5#bb00aa
           ${aurasExampleNameDonutHole}: circle 20 40#ffff00
           ${aurasExampleNameDonutCone}: cone arc=30 10 20#ffff00
           ${aurasExampleNameRangeCircles} 30/60/90: circle 30.5 30.9#000000 60.5 60.9#000000 90.5 90.9#000000
           ${aurasExampleNameRangeArcs} 30/60/90: cone arc=135 30.5 30.9#000000 60.5 60.9#000000 90.5 90.9#000000
           ${aurasExampleNameLineOfSight}: beam width=0.4 150#ffff00
           </font></pre>
           <dl>
             <dt>${aurasExampleNameGmRedSquare}</dt><dd>${aurasExampleTextGmRedSquare}</dd>
             <dt>${aurasExampleNameGmRed}</dt><dd>${aurasExampleTextGmRed}</dd>
             <dt>${aurasExampleNameOwner}</dt><dd>${aurasExampleTextOwner}</dd>
             <dt>${aurasExampleNameAllPlayers}</dt><dd>${aurasExampleTextAllPlayers}</dd>
             <dt>${aurasExampleNameSideFields}</dt><dd>${aurasExampleTextSideFields}</dd>
             <dt>${aurasExampleNameDonutCone}</dt><dd>${aurasExampleTextDonutCone}</dd>
             <dt>${aurasExampleNameRangeCircles}</dt><dd>${aurasExampleTextRangeCircles}</dd>
             <dt>${aurasExampleNameRangeArcs}</dt><dd>${aurasExampleTextRangeArcs}</dd>
             <dt>${aurasExampleNameLineOfSight}</dt><dd>${aurasExampleTextLineOfSight}</dd>
           </dl>
           """;
    String examplesHalos = wikiLinkHalos; // Provide the reference to the wiki!
    String htmlLight =
        "<html><body>"
            + wikiLink
            + structureListStart
            + structureListLight
            + structureListClose
            + syntaxHeading
            + syntaxLight
            + optionsTableStart
            + optionsTableLightRows
            + optionsTableEnd
            + footnotesLight
            + examplesHeading
            + examplesLight
            + "</body></html>";
    String htmlAuras =
        "<html><body>"
            + wikiLink
            + structureListStart
            + structureListAuras
            + structureListClose
            + syntaxHeading
            + syntaxAuras
            + optionsTableStart
            + optionsTableAurasRows
            + optionsTableEnd
            + footnotesAuras
            + examplesHeading
            + examplesAuras
            + "</body></html>";

    String htmlSight =
        "<html><body>"
            + wikiLink
            + structureListStart
            + structureListSight
            + structureListClose
            + syntaxHeading
            + syntaxSight
            + optionsTableStart
            + optionsTableSightRows
            + optionsTableEnd
            + footnotesSight
            + examplesHeading
            + examplesSight
            + "</body></html>";

    String htmlHalos =
        "<html><body>"
            + wikiLinkHalos
            + structureListStart
            + structureListHalos
            + structureListClose
            + syntaxHeading
            + syntaxHalos
            + optionsTableHalosRows
            + optionsTableEnd
            + footnotesHalos
            + examplesHeading
            + examplesHalos
            + "</body></html>";

    StringSubstitutor substitute = new StringSubstitutor(parameters);
    String sightResult = substitute.replace(htmlSight);
    String lightResult = substitute.replace(htmlLight);
    String aurasResult = substitute.replace(htmlAuras);
    String halosResult = substitute.replace(htmlHalos);
    return new String[] {sightResult, lightResult, aurasResult, halosResult};
  }
}
