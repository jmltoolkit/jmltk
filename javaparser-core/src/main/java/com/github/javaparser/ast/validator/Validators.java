/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package com.github.javaparser.ast.validator;

import com.github.javaparser.Problem;
import com.github.javaparser.ast.Node;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A validator that will call a collection of validators.
 */
public class Validators implements Validator {

    private final List<Validator> validators = new ArrayList<>();

    public Validators(Validator... validators) {
        this.validators.addAll(Arrays.asList(validators));
    }

    public List<Validator> getValidators() {
        return validators;
    }

    public Validators remove(Validator validator) {
        if (!validators.remove(validator)) {
            throw new AssertionError("Trying to remove a validator that isn't there.");
        }
        return this;
    }

    public Validators replace(Validator oldValidator, Validator newValidator) {
        remove(oldValidator);
        add(newValidator);
        return this;
    }

    public Validators add(Validator newValidator) {
        validators.add(newValidator);
        return this;
    }

    @Override
    public void accept(Node node, ProblemReporter problemReporter) {
        List<Validator> flattened = new ArrayList<>();
        collectValidators(this, flattened);
        int index = 0;
        while (index < flattened.size()) {
            if (isBatchable(flattened.get(index))) {
                int end = index + 1;
                while (end < flattened.size() && isBatchable(flattened.get(end))) {
                    end++;
                }
                acceptBatch(node, flattened.subList(index, end), problemReporter);
                index = end;
            } else {
                flattened.get(index).accept(node, problemReporter);
                index++;
            }
        }
    }

    private static void collectValidators(Validator validator, List<Validator> result) {
        if (validator instanceof Validators) {
            for (Validator child : ((Validators) validator).getValidators()) {
                collectValidators(child, result);
            }
        } else {
            result.add(validator);
        }
    }

    private static boolean isBatchable(Validator validator) {
        return validator instanceof SingleNodeTypeValidator || validator instanceof TreeVisitorValidator;
    }

    private static void acceptBatch(Node node, List<Validator> batch, ProblemReporter problemReporter) {
        int size = batch.size();
        List<List<Problem>> problems = new ArrayList<>(size);
        ProblemReporter[] reporters = new ProblemReporter[size];
        for (int i = 0; i < size; i++) {
            List<Problem> validatorProblems = new ArrayList<>();
            problems.add(validatorProblems);
            reporters[i] = new ProblemReporter(validatorProblems::add);
            Validator validator = batch.get(i);
            if (validator instanceof SingleNodeTypeValidator) {
                ((SingleNodeTypeValidator<?>) validator).validateNode(node, reporters[i]);
            }
        }
        walk(node, batch, reporters);
        for (int i = 0; i < size; i++) {
            for (Problem problem : problems.get(i)) {
                problemReporter.report(problem);
            }
        }
    }

    private static void walk(Node node, List<Validator> batch, ProblemReporter[] reporters) {
        for (int i = 0; i < batch.size(); i++) {
            Validator validator = batch.get(i);
            if (validator instanceof SingleNodeTypeValidator) {
                ((SingleNodeTypeValidator<?>) validator).validateNode(node, reporters[i]);
            } else {
                ((TreeVisitorValidator) validator).validateNode(node, reporters[i]);
            }
        }
        for (Node child : node.getChildNodes()) {
            walk(child, batch, reporters);
        }
    }
}
