package com.commitguard.analyzer;

import com.commitguard.analyzer.CommitMetadata.ChangeType;
import com.commitguard.analyzer.CommitMetadata.FileChange;
import org.eclipse.jgit.diff.DiffEntry;
import org.eclipse.jgit.diff.DiffFormatter;
import org.eclipse.jgit.diff.Edit;
import org.eclipse.jgit.diff.EditList;
import org.eclipse.jgit.diff.RawTextComparator;
import org.eclipse.jgit.errors.MissingObjectException;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectReader;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.patch.FileHeader;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevTree;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.treewalk.AbstractTreeIterator;
import org.eclipse.jgit.treewalk.CanonicalTreeParser;
import org.eclipse.jgit.treewalk.EmptyTreeIterator;
import org.eclipse.jgit.util.io.DisabledOutputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Computes file-level diff entries and line insertion/deletion counts for a Git commit
 * using JGit's {@link DiffFormatter}, handling initial commits, missing parent objects,
 * renames, deletions, and binary files safely.
 */
@Component
public class DiffAnalyzer {

    private static final Logger log = LoggerFactory.getLogger(DiffAnalyzer.class);

    public List<FileChange> analyzeCommitDiff(Repository repository, RevWalk revWalk, RevCommit commit)
            throws IOException {
        try (ObjectReader reader = repository.newObjectReader();
             DiffFormatter diffFormatter = new DiffFormatter(DisabledOutputStream.INSTANCE)) {

            diffFormatter.setRepository(repository);
            diffFormatter.setDiffComparator(RawTextComparator.DEFAULT);
            diffFormatter.setDetectRenames(true);

            AbstractTreeIterator oldTreeIterator = resolveParentTreeIterator(revWalk, reader, commit);
            AbstractTreeIterator newTreeIterator = prepareTreeParser(reader, revWalk.parseTree(commit.getTree().getId()));

            List<DiffEntry> entries = diffFormatter.scan(oldTreeIterator, newTreeIterator);
            List<FileChange> fileChanges = new ArrayList<>(entries.size());

            for (DiffEntry entry : entries) {
                FileHeader fileHeader = diffFormatter.toFileHeader(entry);
                boolean binary = fileHeader.getPatchType() != FileHeader.PatchType.UNIFIED;

                int insertions = 0;
                int deletions = 0;
                if (!binary) {
                    EditList editList = fileHeader.toEditList();
                    for (Edit edit : editList) {
                        insertions += edit.getLengthB();
                        deletions += edit.getLengthA();
                    }
                }

                ChangeType changeType = mapChangeType(entry.getChangeType());
                String filePath = resolvePrimaryPath(entry, changeType);
                String oldPath = (changeType == ChangeType.RENAMED || changeType == ChangeType.COPIED)
                        ? normalizePath(entry.getOldPath())
                        : null;

                fileChanges.add(new FileChange(
                        filePath,
                        oldPath,
                        changeType,
                        insertions,
                        deletions,
                        binary
                ));
            }

            return fileChanges;
        }
    }

    private AbstractTreeIterator resolveParentTreeIterator(RevWalk revWalk, ObjectReader reader, RevCommit commit)
            throws IOException {
        if (commit.getParentCount() == 0) {
            return new EmptyTreeIterator();
        }

        ObjectId parentId = commit.getParent(0).getId();
        try {
            RevCommit parent = revWalk.parseCommit(parentId);
            RevTree parentTree = revWalk.parseTree(parent.getTree().getId());
            return prepareTreeParser(reader, parentTree);
        } catch (MissingObjectException ex) {
            // Shallow clones may lack the parent object at the graft boundary.
            log.warn("Parent commit {} missing for commit {}; falling back to empty tree diff",
                    parentId.getName(), commit.getName());
            return new EmptyTreeIterator();
        }
    }

    private CanonicalTreeParser prepareTreeParser(ObjectReader reader, RevTree tree) throws IOException {
        CanonicalTreeParser parser = new CanonicalTreeParser();
        parser.reset(reader, tree.getId());
        return parser;
    }

    private ChangeType mapChangeType(DiffEntry.ChangeType jgitType) {
        return switch (jgitType) {
            case ADD -> ChangeType.ADDED;
            case MODIFY -> ChangeType.MODIFIED;
            case DELETE -> ChangeType.DELETED;
            case RENAME -> ChangeType.RENAMED;
            case COPY -> ChangeType.COPIED;
        };
    }

    private String resolvePrimaryPath(DiffEntry entry, ChangeType changeType) {
        if (changeType == ChangeType.DELETED) {
            return normalizePath(entry.getOldPath());
        }
        return normalizePath(entry.getNewPath());
    }

    private String normalizePath(String path) {
        return path == null ? "" : path.replace('\\', '/');
    }
}
